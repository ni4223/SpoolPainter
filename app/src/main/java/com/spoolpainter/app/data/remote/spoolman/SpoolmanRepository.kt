package com.spoolpainter.app.data.remote.spoolman

import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.JsonSyntaxException
import com.spoolpainter.app.data.local.SettingsRepository
import com.spoolpainter.app.data.local.TagStore
import com.spoolpainter.app.data.local.presets.MaterialPresetSource
import com.spoolpainter.app.di.AppScope
import com.spoolpainter.app.di.IoDispatcher
import com.spoolpainter.app.domain.models.ExternalFilamentPage
import com.spoolpainter.app.domain.models.SpoolmanFilament
import com.spoolpainter.app.domain.models.SpoolmanInfo
import com.spoolpainter.app.domain.models.SpoolmanSpool
import com.spoolpainter.app.domain.models.SpoolmanTag
import com.spoolpainter.app.domain.models.SpoolmanVendor
import com.spoolpainter.app.domain.models.TagConflictBody
import com.spoolpainter.app.domain.primitives.CardUid
import com.spoolpainter.app.domain.primitives.ColorHexCodec
import com.spoolpainter.app.domain.primitives.ExtraCardUidsCodec
import com.spoolpainter.app.domain.primitives.SpoolTagUids
import com.spoolpainter.app.domain.primitives.SpoolmanVersion
import com.spoolpainter.app.domain.usecases.NewFilamentRequest
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import retrofit2.Response
import java.io.IOException
import java.util.concurrent.CancellationException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.Volatile

@Singleton
open class SpoolmanRepository @Inject constructor(
    private val settings: SettingsRepository,
    private val apiFactory: SpoolmanApiFactory,
    @AppScope private val scope: CoroutineScope,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    private val _connectivity = MutableStateFlow<ConnectivityState>(ConnectivityState.Unknown)
    open val connectivity: StateFlow<ConnectivityState> = _connectivity.asStateFlow()

    private val _vendors = MutableStateFlow<List<SpoolmanVendor>>(emptyList())
    open val vendors: StateFlow<List<SpoolmanVendor>> = _vendors.asStateFlow()

    private val _filaments = MutableStateFlow<List<SpoolmanFilament>>(emptyList())
    open val filaments: StateFlow<List<SpoolmanFilament>> = _filaments.asStateFlow()

    private val _spools = MutableStateFlow<List<SpoolmanSpool>>(emptyList())
    open val spools: StateFlow<List<SpoolmanSpool>> = _spools.asStateFlow()

    private val _nativeTagSupport = MutableStateFlow<NativeTagSupport>(NativeTagSupport.Unknown)
    open val nativeTagSupport: StateFlow<NativeTagSupport> = _nativeTagSupport.asStateFlow()

    // The URL the API client is bound to, set after each bind. Settings checks
    // the version on each new value (U29: Settings is the only place that asks).
    private val _boundUrl = MutableStateFlow("")
    open val boundUrl: StateFlow<String> = _boundUrl.asStateFlow()

    // Latest GET api/v1/info payload (refreshed by testConnection — the only
    // place info is probed today). Drives supportsExternalDbSearch() gating.
    private val _serverInfo = MutableStateFlow<SpoolmanInfo?>(null)
    open val serverInfo: StateFlow<SpoolmanInfo?> = _serverInfo.asStateFlow()

    @Volatile
    private var cachedApi: SpoolmanApi? = null

    init {
        settings.settings
            .map { it.url }
            .distinctUntilChanged()
            .onEach { url ->
                cachedApi = if (url.isBlank()) {
                    null
                } else {
                    runCatching { apiFactory.create(url) }.getOrNull()
                }
                _vendors.value = emptyList()
                _filaments.value = emptyList()
                _spools.value = emptyList()
                _serverInfo.value = null
                _connectivity.value = ConnectivityState.Unknown
                _nativeTagSupport.value = NativeTagSupport.Unknown
                _boundUrl.value = url
                // Auto-register extra-field schemas + populate caches on every
                // URL bind. The user shouldn't have to tap Test Connection or
                // Refresh just to use the app — first reachable Spoolman wins.
                // U29 S12e: card_uids only while Card UIDs is the list in use.
                if (cachedApi != null) {
                    runCatching { ensureExtraFieldsRegistered() }
                    runCatching { refresh() }
                }
            }
            .launchIn(scope)
    }

    open suspend fun testConnection(): SpoolmanOutcome<String> {
        val api = cachedApi ?: return urlNotConfigured()
        return performHttp("getInfo") { api.getInfo() }.map { info ->
            _serverInfo.value = info
            info.version ?: "unknown"
        }
    }

    /**
     * SpoolmanDB search — `GET /api/v1/external/filament/search` (server
     * ≥ 0.26.0, gate via [supportsExternalDbSearch]). Returns the page plus
     * the total match count from the `x-total-count` response header; when
     * the header is absent (older servers — gated anyway) it falls back to
     * the page size.
     */
    open suspend fun searchExternalFilaments(
        query: String,
        limit: Int = 20,
        offset: Int = 0,
    ): SpoolmanOutcome<ExternalFilamentPage> {
        val api = cachedApi ?: return urlNotConfigured()
        return performHttpResponse("searchExternalFilaments") {
            api.searchExternalFilaments(query, limit, offset)
        }.map { response ->
            val items = response.body()!!
            // OkHttp header lookup is case-insensitive, so "x-total-count"
            // matches however the server capitalises it.
            val totalCount = response.headers()["x-total-count"]
                ?.trim()
                ?.toIntOrNull()
                ?: items.size
            ExternalFilamentPage(items = items, totalCount = totalCount)
        }
    }

    /**
     * Asks the server its version and records whether it can hold native
     * tags. Kept for the session: a failed probe keeps the last answer, a URL
     * change resets it to Unknown. Only Settings asks (on open and after a URL
     * save) and the list switch; Reads and Writes trust the picked list.
     */
    open suspend fun checkServerVersion(): NativeTagSupport {
        val api = cachedApi ?: return _nativeTagSupport.value
        val outcome = performHttp("getInfo") { api.getInfo() }
        if (outcome is SpoolmanOutcome.Success && cachedApi === api) {
            val version = outcome.data.version?.trim()?.takeIf { it.isNotEmpty() }
            _nativeTagSupport.value = if (version != null && SpoolmanVersion.supportsNativeTags(version)) {
                NativeTagSupport.Supported(version)
            } else {
                NativeTagSupport.Unsupported(version)
            }
        }
        return _nativeTagSupport.value
    }

    /** Whether native tags can be used, asking the server first if this
     *  session doesn't know yet. Null: still unknown (the version check
     *  failed). For the list switch only. */
    private suspend fun nativeTagsUsable(): Boolean? {
        val support = _nativeTagSupport.value
            .let { if (it is NativeTagSupport.Unknown) checkServerVersion() else it }
        return when (support) {
            is NativeTagSupport.Supported -> true
            is NativeTagSupport.Unsupported -> false
            NativeTagSupport.Unknown -> null
        }
    }

    /**
     * The one tag list in use (U29 S12e): the list picked in Settings, with no
     * version check. Settings only lets native be picked on 0.27+; if the
     * server is older later on, Spoolman's error shows on the Read or Write.
     */
    open fun tagStoreInUse(): TagStore = settings.settings.value.trustedTagStore

    /**
     * Every spool holding [uid] in the list in use, archived included.
     * Read-only. A Read shows these; move-on-bind moves the tag off them, so
     * "Re-pair this tag…" names the same spool a Read would. The other list is
     * never looked at (S12e). Spoolman native tags: Spoolman's own tag search
     * (`?tag=`). Card UIDs: the spool list matched on card_uids, an extra field
     * Spoolman has no search for.
     */
    open suspend fun findTagHolders(uid: CardUid): SpoolmanOutcome<List<SpoolmanSpool>> {
        if (uid.hex.isEmpty()) return SpoolmanOutcome.Success(emptyList())
        val api = cachedApi ?: return urlNotConfigured()
        return when (tagStoreInUse()) {
            TagStore.Native -> performHttp("findSpoolsByTag") {
                api.findSpoolsByTag(tag = uid.hex, allowArchived = true)
            }.flatMap { spools ->
                // One tag, one spool: more means the filter was ignored (F4,
                // Spoolman older than 0.27).
                if (spools.size > 1) {
                    SpoolmanOutcome.ParseError(
                        IllegalStateException(
                            "Spoolman's tag search returned ${spools.size} spools for one tag. $NATIVE_NEEDS_0_27",
                        ),
                    )
                } else {
                    // Also a one-spool old server: count a spool only if it
                    // really lists the tag (older servers list no tags).
                    SpoolmanOutcome.Success(spools.filter { uid in SpoolTagUids.native(it) })
                }
            }
            TagStore.CardUids -> performHttp("listSpools") {
                api.listSpools(limit = 1000, offset = 0, allowArchived = true)
            }.map { all -> all.filter { uid in SpoolTagUids.cardUids(it) } }
        }
    }

    /** Every spool, archived included, fresh from the server. */
    open suspend fun fetchAllSpools(): SpoolmanOutcome<List<SpoolmanSpool>> {
        val api = cachedApi ?: return urlNotConfigured()
        return performHttp("listSpools") {
            api.listSpools(limit = 1000, offset = 0, allowArchived = true)
        }
    }

    open suspend fun getSpool(spoolId: Int): SpoolmanOutcome<SpoolmanSpool> {
        val api = cachedApi ?: return urlNotConfigured()
        return performHttp("getSpool") { api.getSpool(spoolId) }
    }

    open suspend fun getFilament(filamentId: Int): SpoolmanOutcome<SpoolmanFilament> {
        val api = cachedApi ?: return urlNotConfigured()
        return performHttp("getFilament") { api.getFilament(filamentId) }
    }

    /**
     * Idempotent PATCH (Q-U8-13=A): reads the cache, builds a sparse body
     * containing only fields whose stored value differs from the requested
     * value. If nothing differs, returns Success(currentFilament) without an
     * HTTP call. On Success, swaps the new filament into the cache.
     */
    open suspend fun patchFilament(
        filamentId: Int,
        body: PatchFilamentBody,
    ): SpoolmanOutcome<SpoolmanFilament> {
        val api = cachedApi ?: return urlNotConfigured()
        val current = _filaments.value.find { it.id == filamentId }
        val sparse = if (current == null) body else sparseDiff(current, body)
        if (current != null && sparse.isEmpty()) {
            return SpoolmanOutcome.Success(current)
        }
        return performHttp("patchFilament") { api.patchFilament(filamentId, sparse) }
            .also { o ->
                if (o is SpoolmanOutcome.Success) {
                    replaceFilamentInCache(o.data)
                    refreshAfterWrite()
                }
            }
    }

    /**
     * Existing-filament path (Q-U8-12=A). Skips the matcher / no-filament POST.
     *   1. Fresh getFilament (defensive — cache may be stale).
     *   2. If overrides differ from stored → patchFilament (idempotency-skipped if equal).
     *   3. createSpool (filament_id) — caller links the UID via linkTagToSpool.
     */
    open suspend fun createSpoolForExistingFilament(
        filamentId: Int,
        expanderOverrides: ExpanderOverrides,
    ): SpoolmanOutcome<SpoolmanSpool> {
        val api = cachedApi ?: return urlNotConfigured()
        return performHttp("getFilament") { api.getFilament(filamentId) }
            .flatMap { filament -> applyOverridesIfNeeded(filament, expanderOverrides) }
            .flatMap { patched ->
                val filament = patched.filament
                createSpoolStep(
                    api,
                    filament,
                    spoolPrice = expanderOverrides.spoolPrice,
                    spoolWeight = expanderOverrides.spoolWeightForSpool,
                )
            }
            .also { outcome ->
                if (outcome is SpoolmanOutcome.Success) {
                    prependSpool(outcome.data)
                    refreshAfterWrite()
                }
            }
    }

    /**
     * Existing-spool variant edit (UI-13 partial). Narrow sibling of the
     * old applyOverridesToFilamentOfSpool — handles ONLY variant. Density
     * / weight / spool_weight / price are locked read-only on the
     * existing-spool path in v2.0.2 (decision J), so this is the single
     * legitimate filament-record edit from that path.
     *
     * Reuses the existing extra-merge encoding so other extra fields the
     * user (or another tool) put on the filament are preserved.
     */
    open suspend fun applyVariantToFilamentOfSpool(
        spoolId: Int,
        variant: String,
    ): SpoolmanOutcome<SpoolmanFilament> {
        val canon = canonVariant(variant)
            ?: return SpoolmanOutcome.ParseError(IllegalStateException("blank variant"))
        val api = cachedApi ?: return urlNotConfigured()
        val cachedSpool = _spools.value.find { it.id == spoolId }
        val filamentId = cachedSpool?.filament?.id
            ?: return performHttp("getSpool") { api.getSpool(spoolId) }
                .flatMap { spool ->
                    val fid = spool.filament?.id
                        ?: return@flatMap SpoolmanOutcome.ParseError(
                            IllegalStateException("no filament on spool $spoolId"),
                        )
                    performHttp("getFilament") { api.getFilament(fid) }
                        .flatMap { filament -> patchVariantIfChanged(filament, canon) }
                }
        return performHttp("getFilament") { api.getFilament(filamentId) }
            .flatMap { filament -> patchVariantIfChanged(filament, canon) }
    }

    private suspend fun patchVariantIfChanged(
        filament: SpoolmanFilament,
        canonVariant: String,
    ): SpoolmanOutcome<SpoolmanFilament> {
        val storedVariant = decodeJsonString(filament.extra?.get("variant"))
        if (storedVariant == canonVariant) return SpoolmanOutcome.Success(filament)
        val mergedExtra = (filament.extra ?: emptyMap()) +
            ("variant" to GSON.toJson(canonVariant))
        return patchFilament(filament.id, PatchFilamentBody(extra = mergedExtra))
    }

    /**
     * Existing-spool Save: resolve the spool's filament fresh from the server
     * and PATCH only the overrides that differ from it.
     * [FilamentPatchResult.wrote] is false when nothing differed and no HTTP
     * write was made (U32 B2: the caller must not report that as "Updated").
     */
    open suspend fun applyOverridesToFilamentOfSpool(
        spoolId: Int,
        overrides: ExpanderOverrides,
    ): SpoolmanOutcome<FilamentPatchResult> {
        if (overrides == ExpanderOverrides.EMPTY) {
            // Nothing to do — caller can ignore the result.
            return SpoolmanOutcome.ParseError(IllegalStateException("no overrides"))
        }
        val api = cachedApi ?: return urlNotConfigured()
        val cachedSpool = _spools.value.find { it.id == spoolId }
        val filamentId = cachedSpool?.filament?.id
            ?: return performHttp("getSpool") { api.getSpool(spoolId) }
                .flatMap { spool ->
                    val fid = spool.filament?.id
                        ?: return@flatMap SpoolmanOutcome.ParseError(
                            IllegalStateException("no filament on spool $spoolId"),
                        )
                    performHttp("getFilament") { api.getFilament(fid) }
                        .flatMap { filament -> applyOverridesIfNeeded(filament, overrides) }
                }
        return performHttp("getFilament") { api.getFilament(filamentId) }
            .flatMap { filament -> applyOverridesIfNeeded(filament, overrides) }
    }

    /**
     * Single seam for spool-level PATCH. Carries `remaining_weight` and
     * `price` together when both are dirty — one HTTP request.
     *
     * `extra: null` is safe — Spoolman PATCH treats omitted fields as
     * "don't change" and Gson omits null fields from the body.
     */
    open suspend fun patchSpoolFields(
        spoolId: Int,
        body: SpoolPatchBody,
    ): SpoolmanOutcome<SpoolmanSpool> {
        val api = cachedApi ?: return urlNotConfigured()
        return performHttp("patchSpool") { api.patchSpool(spoolId, body) }
            .also { o ->
                if (o is SpoolmanOutcome.Success) {
                    replaceSpoolInCache(o.data)
                    refreshAfterWrite()
                }
            }
    }

    private suspend fun applyOverridesIfNeeded(
        filament: SpoolmanFilament,
        overrides: ExpanderOverrides,
    ): SpoolmanOutcome<FilamentPatchResult> {
        // Variant is the only "extra"-bound override here. Merge it into the
        // existing extra map so we don't blow away other custom fields the
        // user (or another tool) put on the filament. Encoding uses the same
        // double-JSON-string convention as resolveOrCreateFilament line ~473
        // so reads via decodeJsonString round-trip cleanly.
        val variantNormalised = canonVariant(overrides.variant)
        val mergedExtra: Map<String, String>? = if (variantNormalised == null) {
            null
        } else {
            val current = filament.extra ?: emptyMap()
            current + ("variant" to GSON.toJson(variantNormalised))
        }
        val body = PatchFilamentBody(
            // U33: compare RGB to RGB and keep a stored RRGGBBAA alpha, so an
            // untouched transparent colour is never rewritten.
            color_hex = ColorHexCodec.overrideFor(overrides.colorHex, filament.color_hex),
            settings_extruder_temp = overrides.extruderTemp,
            settings_bed_temp = overrides.bedTemp,
            density = overrides.density,
            diameter = overrides.diameter,
            weight = overrides.weight,
            spool_weight = overrides.spoolWeight,
            price = overrides.price,
            extra = mergedExtra,
        )
        // U32: diff against the fresh server copy, not the cache, so the
        // caller learns whether anything was actually written.
        val sparse = sparseDiff(filament, body)
        if (sparse.isEmpty()) return SpoolmanOutcome.Success(FilamentPatchResult(filament, wrote = false))
        val api = cachedApi ?: return urlNotConfigured()
        return performHttp("patchFilament") { api.patchFilament(filament.id, sparse) }
            .also { o ->
                if (o is SpoolmanOutcome.Success) {
                    replaceFilamentInCache(o.data)
                    refreshAfterWrite()
                }
            }
            .map { FilamentPatchResult(it, wrote = true) }
    }

    private fun sparseDiff(
        current: SpoolmanFilament,
        body: PatchFilamentBody,
    ): PatchFilamentBody = PatchFilamentBody(
        name = body.name?.takeIf { it != current.name },
        color_hex = body.color_hex?.takeIf { !it.equals(current.color_hex, ignoreCase = true) },
        settings_extruder_temp = body.settings_extruder_temp?.takeIf { it != current.settings_extruder_temp },
        settings_bed_temp = body.settings_bed_temp?.takeIf { it != current.settings_bed_temp },
        density = body.density?.takeIf { it != current.density },
        diameter = body.diameter?.takeIf { it != current.diameter },
        weight = body.weight?.takeIf { it != current.weight },
        spool_weight = body.spool_weight?.takeIf { it != current.spool_weight },
        price = body.price?.takeIf { it != current.price },
        extra = body.extra?.takeIf { it != current.extra },
    )

    private fun PatchFilamentBody.isEmpty(): Boolean =
        name == null && color_hex == null &&
            settings_extruder_temp == null && settings_bed_temp == null &&
            density == null && diameter == null && weight == null &&
            spool_weight == null && price == null && extra == null

    /** Links [uid] to [spoolId] in the list in use (U29 S12e: one list only;
     *  the other is left alone). Idempotent. */
    open suspend fun linkTagToSpool(spoolId: Int, uid: CardUid): SpoolmanOutcome<SpoolmanSpool> {
        if (uid.hex.isEmpty()) return invalidArg("uid is empty")
        return writeTag(spoolId, uid, add = true)
    }

    /** Takes [uid] off [spoolId] in the list in use. Only used inside a move. */
    open suspend fun unlinkTagFromSpool(spoolId: Int, uid: CardUid): SpoolmanOutcome<SpoolmanSpool> {
        if (uid.hex.isEmpty()) return invalidArg("uid is empty")
        return writeTag(spoolId, uid, add = false)
    }

    /**
     * Adds or removes [uid] in the given list, whichever is in use. For the
     * list switch (D7), which writes the list being switched to and refreshes
     * once at the end, so this doesn't refresh the caches.
     */
    open suspend fun writeTagInStore(
        store: TagStore,
        spoolId: Int,
        uid: CardUid,
        add: Boolean,
    ): SpoolmanOutcome<SpoolmanSpool> {
        if (uid.hex.isEmpty()) return invalidArg("uid is empty")
        val api = cachedApi ?: return urlNotConfigured()
        if (store == TagStore.Native) {
            when (nativeTagsUsable()) {
                true -> Unit
                false -> return nativeUnsupported()
                null -> return versionUnknown()
            }
        }
        return writeOneStore(api, store, spoolId, uid, add, refreshAfter = false)
    }

    private suspend fun writeTag(spoolId: Int, uid: CardUid, add: Boolean): SpoolmanOutcome<SpoolmanSpool> {
        val api = cachedApi ?: return urlNotConfigured()
        return writeOneStore(api, tagStoreInUse(), spoolId, uid, add, refreshAfter = true)
    }

    private suspend fun writeOneStore(
        api: SpoolmanApi,
        store: TagStore,
        spoolId: Int,
        uid: CardUid,
        add: Boolean,
        refreshAfter: Boolean,
    ): SpoolmanOutcome<SpoolmanSpool> = when (store) {
        TagStore.CardUids -> writeCardUids(api, spoolId, uid, add, refreshAfter)
        TagStore.Native -> writeNativeTag(api, spoolId, uid, add, refreshAfter)
    }

    private suspend fun writeCardUids(
        api: SpoolmanApi,
        spoolId: Int,
        uid: CardUid,
        add: Boolean,
        refreshAfter: Boolean,
    ): SpoolmanOutcome<SpoolmanSpool> = executeWithExtraFieldsBootstrap(includeCardUids = true) {
        performHttp("getSpool") { api.getSpool(spoolId) }.flatMap { spool ->
            val current = SpoolTagUids.cardUids(spool)
            if ((uid in current) == add) {
                replaceSpoolInCache(spool)
                SpoolmanOutcome.Success(spool)
            } else {
                val newUids = if (add) current + uid else current.filterNot { it == uid }
                val newExtra = (spool.extra ?: emptyMap()) +
                    ("card_uids" to ExtraCardUidsCodec.encode(newUids))
                performHttp("patchSpool") {
                    api.patchSpool(spoolId, SpoolPatchBody(extra = newExtra))
                }.also { o ->
                    if (o is SpoolmanOutcome.Success) {
                        replaceSpoolInCache(o.data)
                        if (refreshAfter) refreshAfterWrite()
                    }
                }
            }
        }
    }

    // Native tags, Spoolman 0.27+ only. Older servers have no tag route (404).
    private suspend fun writeNativeTag(
        api: SpoolmanApi,
        spoolId: Int,
        uid: CardUid,
        add: Boolean,
        refreshAfter: Boolean,
    ): SpoolmanOutcome<SpoolmanSpool> =
        performHttp("getSpool") { api.getSpool(spoolId) }.flatMap { spool ->
            val held = uid in SpoolTagUids.native(spool)
            if (held == add) {
                replaceSpoolInCache(spool)
                return@flatMap SpoolmanOutcome.Success(spool)
            }
            val outcome = if (add) {
                performHttp("linkTag") { api.linkTag(spoolId, TagLinkBody(uid = uid.hex)) }
                    .map { }
                    .let(::readableTagConflict)
                    .let(::readableNoTagRoute)
            } else {
                performHttp("unlinkTag", emptyBody = Unit) { api.unlinkTag(spoolId, uid.hex) }
                    .let { o ->
                        // 404: the spool doesn't hold it (anymore). Nothing to remove.
                        if (o is SpoolmanOutcome.HttpError && o.code == 404) SpoolmanOutcome.Success(Unit) else o
                    }
            }
            outcome.map {
                val others = spool.tags.orEmpty().filter { SpoolTagUids.normalise(it.uid) != uid }
                val updated = spool.copy(tags = if (add) others + SpoolmanTag(uid = uid.hex) else others)
                replaceSpoolInCache(updated)
                if (refreshAfter) refreshAfterWrite()
                updated
            }
        }

    /** A 409 on link names the holder; say it in words. */
    private fun readableTagConflict(outcome: SpoolmanOutcome<Unit>): SpoolmanOutcome<Unit> {
        if (outcome !is SpoolmanOutcome.HttpError || outcome.code != 409) return outcome
        val body = runCatching { GSON.fromJson(outcome.message, TagConflictBody::class.java) }.getOrNull()
        val message = when {
            body?.spool_id != null -> "This tag is on spool #${body.spool_id} in Spoolman native tags."
            body?.filament_id != null ->
                "This tag is linked to filament #${body.filament_id} in Spoolman. Unlink it there first."
            else -> body?.message ?: outcome.message
        }
        return SpoolmanOutcome.HttpError(409, message)
    }

    /** A 404 on link: getSpool just found the spool, so the server has no
     *  tag route, i.e. it's older than 0.27. */
    private fun readableNoTagRoute(outcome: SpoolmanOutcome<Unit>): SpoolmanOutcome<Unit> =
        if (outcome is SpoolmanOutcome.HttpError && outcome.code == 404) nativeUnsupported() else outcome

    // ParseError with an IllegalStateException: the UI shows the message as is.
    private fun nativeUnsupported(): SpoolmanOutcome<Nothing> =
        SpoolmanOutcome.ParseError(IllegalStateException(NATIVE_NEEDS_0_27))

    // The list switch couldn't check the version (often: Spoolman offline).
    private fun versionUnknown(): SpoolmanOutcome<Nothing> =
        SpoolmanOutcome.NetworkError(VersionUnknownException())

    // F-6 (v2.0.3): throttled refresh used by app-foreground hook + Read-arm
    // path + pull-to-refresh. Mutex serialises concurrent calls so a stale
    // foreground hook + a Read-tap landing within the same tick collapse
    // into one refresh. force=true bypasses the throttle for explicit
    // user-initiated PTR.
    private val refreshMutex = Mutex()
    @Volatile
    private var lastRefreshEpochMs: Long? = null
    private val MIN_REFRESH_INTERVAL_MS = 5_000L

    open suspend fun refreshIfStale(force: Boolean = false): SpoolmanOutcome<Unit> {
        // Without a configured URL there's nothing to refresh — bail before
        // taking the mutex so PTR / foreground / Read paths are all no-ops
        // when the user hasn't set up Spoolman yet.
        cachedApi ?: return urlNotConfigured()
        return refreshMutex.withLock {
            val now = Clock.System.now().toEpochMilliseconds()
            val last = lastRefreshEpochMs
            if (!force && last != null && now - last < MIN_REFRESH_INTERVAL_MS) {
                return@withLock SpoolmanOutcome.Success(Unit)
            }
            val outcome = refresh()
            if (outcome is SpoolmanOutcome.Success) {
                lastRefreshEpochMs = Clock.System.now().toEpochMilliseconds()
            }
            outcome
        }
    }

    suspend fun refresh(): SpoolmanOutcome<Unit> {
        val api = cachedApi ?: return urlNotConfigured()
        val vendorsOutcome = performHttp("listVendors") { api.listVendors() }
        if (vendorsOutcome !is SpoolmanOutcome.Success) {
            @Suppress("UNCHECKED_CAST")
            return vendorsOutcome as SpoolmanOutcome<Unit>
        }
        val filamentsOutcome = performHttp("listFilaments") { api.listFilaments() }
        if (filamentsOutcome !is SpoolmanOutcome.Success) {
            @Suppress("UNCHECKED_CAST")
            return filamentsOutcome as SpoolmanOutcome<Unit>
        }
        // limit=1000 to defeat Spoolman's default 100-cap (would silently
        // truncate freshly-created entries on instances >100 spools).
        // allow_archived=true so archived spools are present in the cache —
        // the card_uids lookup + move-on-bind need them. The
        // dropdown filters them out at the UI layer.
        val spoolsOutcome = performHttp("listSpools") {
            api.listSpools(limit = 1000, offset = 0, allowArchived = true)
        }
        if (spoolsOutcome !is SpoolmanOutcome.Success) {
            @Suppress("UNCHECKED_CAST")
            return spoolsOutcome as SpoolmanOutcome<Unit>
        }
        _vendors.value = vendorsOutcome.data
        _filaments.value = filamentsOutcome.data
        _spools.value = spoolsOutcome.data
        return SpoolmanOutcome.Success(Unit)
    }

    /**
     * Resolves vendor + filament + creates a spool with no `extra.card_uids`.
     * The caller (use case) records the UID via [linkTagToSpool] once it
     * has the UID — same call shape for tap-first and form-first flows. This
     * keeps spool-creation honest: it never lies about a UID it doesn't yet
     * know about.
     */
    /**
     * Fire-and-forget refresh after a successful Spoolman mutation. Keeps
     * vendors/filaments/spools caches fresh so derived flows (e.g.
     * MaterialBrandRepository.brands/materials) reflect any side effects
     * the server made — without coupling write success to refresh success.
     */
    private fun refreshAfterWrite() {
        scope.launch { runCatching { refresh() } }
    }

    open suspend fun createSpoolForNewFilament(req: NewFilamentRequest): SpoolmanOutcome<SpoolmanSpool> =
        createSpoolForNewFilamentBundle(req).map { it.spool }

    /**
     * Like [createSpoolForNewFilament] but additionally surfaces whether the
     * vendor and filament were freshly POSTed (vs matched against existing
     * records). Callers use the wasFresh flags to drive chain-delete on
     * orphan-cleanup paths.
     */
    open suspend fun createSpoolForNewFilamentBundle(req: NewFilamentRequest): SpoolmanOutcome<NewSpoolBundle> {
        val vendorName = req.vendorName.trim().takeIf { it.isNotEmpty() }
            ?: return invalidArg("vendorName is empty")
        val materialName = req.materialName.trim().takeIf { it.isNotEmpty() }
            ?: return invalidArg("materialName is empty")
        val api = cachedApi ?: return urlNotConfigured()

        // SpoolmanDB import: when this create originates from an external
        // filament pick, the vendor's external_id is the manufacturer name
        // (Spoolman's convention for external-DB vendors).
        val vendorExternalId = req.externalFilamentId?.let { vendorName }

        return resolveOrCreateVendor(api, vendorName, externalId = vendorExternalId)
            .flatMap { resolvedVendor ->
                resolveOrCreateFilament(
                    api,
                    resolvedVendor.value,
                    materialName,
                    req,
                    externalId = req.externalFilamentId,
                )
                    .flatMap { resolvedFilament ->
                        createSpoolStep(
                            api,
                            resolvedFilament.value,
                            spoolPrice = req.expanderOverrides.spoolPrice,
                            spoolWeight = req.expanderOverrides.spoolWeightForSpool,
                        ).map { spool ->
                            NewSpoolBundle(
                                spool = spool,
                                filamentWasFresh = resolvedFilament.wasCreatedFresh,
                                // Reused-filament-on-fresh-vendor edge: trust the
                                // filament's wasCreatedFresh. If filament was
                                // matched (false), the vendor it points to is
                                // by-definition not ours to clean up either.
                                vendorWasFresh = resolvedVendor.wasCreatedFresh && resolvedFilament.wasCreatedFresh,
                                filamentId = resolvedFilament.value.id,
                                vendorId = resolvedVendor.value.id,
                            )
                        }
                    }
            }
            .also { outcome ->
                if (outcome is SpoolmanOutcome.Success) {
                    prependSpool(outcome.data.spool)
                    refreshAfterWrite()
                }
            }
    }

    /**
     * Best-effort registration of the extra-field schemas. Each side (spool /
     * filament) is attempted independently — a failure on one does not block
     * the other. Returns Success if every needed POST landed; otherwise
     * returns the first non-Success outcome but ALL attempts have already run.
     * U29 S12e: the spool's card_uids field only when [includeCardUids]; by
     * default, only while Card UIDs is picked, so a Spoolman used with native
     * tags never gets the field.
     */
    open suspend fun ensureExtraFieldsRegistered(
        includeCardUids: Boolean = settings.settings.value.trustedTagStore == TagStore.CardUids,
    ): SpoolmanOutcome<Unit> {
        val api = cachedApi ?: return urlNotConfigured()
        val spoolResult = if (includeCardUids) registerSpoolCardUids(api) else SpoolmanOutcome.Success(Unit)
        val filamentResult = registerFilamentVariant(api)
        return when {
            spoolResult is SpoolmanOutcome.Success && filamentResult is SpoolmanOutcome.Success ->
                SpoolmanOutcome.Success(Unit)
            spoolResult !is SpoolmanOutcome.Success -> {
                @Suppress("UNCHECKED_CAST") spoolResult as SpoolmanOutcome<Unit>
            }
            else -> {
                @Suppress("UNCHECKED_CAST") filamentResult as SpoolmanOutcome<Unit>
            }
        }
    }

    /** Creates Spoolman's card_uids field if it's missing. U29 S12e: before
     *  switching to Card UIDs, since it isn't made while native tags are in use. */
    open suspend fun ensureCardUidsField(): SpoolmanOutcome<Unit> {
        val api = cachedApi ?: return urlNotConfigured()
        return registerSpoolCardUids(api)
    }

    private suspend fun registerSpoolCardUids(api: SpoolmanApi): SpoolmanOutcome<Unit> {
        val fields = performHttp("listFields:spool") { api.listFields("spool") }
        if (fields !is SpoolmanOutcome.Success) {
            @Suppress("UNCHECKED_CAST") return fields as SpoolmanOutcome<Unit>
        }
        if (fields.data.any { it.key == "card_uids" }) return SpoolmanOutcome.Success(Unit)
        val r = performHttp("postField:spool/card_uids") {
            api.postField(
                "spool",
                "card_uids",
                ExtraFieldDef(
                    name = "Card UIDs",
                    field_type = "text",
                    order = 1,
                    default_value = "\"\"",
                ),
            )
        }
        return if (r is SpoolmanOutcome.Success) SpoolmanOutcome.Success(Unit) else {
            @Suppress("UNCHECKED_CAST") r as SpoolmanOutcome<Unit>
        }
    }

    private suspend fun registerFilamentVariant(api: SpoolmanApi): SpoolmanOutcome<Unit> {
        val fields = performHttp("listFields:filament") { api.listFields("filament") }
        if (fields !is SpoolmanOutcome.Success) {
            @Suppress("UNCHECKED_CAST") return fields as SpoolmanOutcome<Unit>
        }
        if (fields.data.any { it.key == "variant" }) return SpoolmanOutcome.Success(Unit)
        val r = performHttp("postField:filament/variant") {
            api.postField(
                "filament",
                "variant",
                ExtraFieldDef(
                    name = "Variant",
                    field_type = "text",
                    order = 1,
                    default_value = "\"\"",
                ),
            )
        }
        return if (r is SpoolmanOutcome.Success) SpoolmanOutcome.Success(Unit) else {
            @Suppress("UNCHECKED_CAST") r as SpoolmanOutcome<Unit>
        }
    }

    /** Retries [block] once after registering the extra fields, when Spoolman
     *  says a field it wrote is unknown. [includeCardUids]: the block writes
     *  card_uids, so that field must exist whatever list is picked. */
    private suspend inline fun <T> executeWithExtraFieldsBootstrap(
        includeCardUids: Boolean = settings.settings.value.trustedTagStore == TagStore.CardUids,
        crossinline block: suspend () -> SpoolmanOutcome<T>,
    ): SpoolmanOutcome<T> {
        val first = block()
        if (first is SpoolmanOutcome.HttpError &&
            first.code == 400 &&
            first.message.contains("Unknown extra field", ignoreCase = true)
        ) {
            val bootstrap = ensureExtraFieldsRegistered(includeCardUids)
            if (bootstrap !is SpoolmanOutcome.Success) {
                @Suppress("UNCHECKED_CAST") return bootstrap as SpoolmanOutcome<T>
            }
            return block()
        }
        return first
    }

    internal suspend fun resolveOrCreateVendor(
        api: SpoolmanApi,
        name: String,
        externalId: String? = null,
    ): SpoolmanOutcome<Resolved<SpoolmanVendor>> {
        return performHttp("listVendors") { api.listVendors() }.flatMap { list ->
            val match = list.firstOrNull { it.name.equals(name, ignoreCase = true) && it.id != null }
            if (match != null) {
                SpoolmanOutcome.Success(Resolved(match, wasCreatedFresh = false))
            } else {
                performHttp("createVendor") {
                    api.createVendor(CreateVendorRequest(name, external_id = externalId))
                }
                    .also { outcome -> if (outcome is SpoolmanOutcome.Success) prependVendor(outcome.data) }
                    .map { vendor -> Resolved(vendor, wasCreatedFresh = true) }
            }
        }
    }

    internal suspend fun resolveOrCreateFilament(
        api: SpoolmanApi,
        vendor: SpoolmanVendor,
        materialName: String,
        req: NewFilamentRequest,
        externalId: String? = null,
    ): SpoolmanOutcome<Resolved<SpoolmanFilament>> {
        val vendorId = vendor.id ?: return SpoolmanOutcome.ParseError(
            IllegalStateException("vendor.id missing for ${vendor.name}"),
        )
        // SpoolmanDB import: an exact external_id match wins over the fuzzy
        // material/colour matcher — if this external filament was already
        // imported once, reuse that record instead of POSTing a duplicate.
        if (externalId != null) {
            _filaments.value.firstOrNull { it.external_id == externalId }?.let { cached ->
                android.util.Log.d(
                    "SpoolmanRepo",
                    "external filament match hit: id=${cached.id} externalId=$externalId",
                )
                return SpoolmanOutcome.Success(Resolved(cached, wasCreatedFresh = false))
            }
        }
        val variantNormalised = canonVariant(req.variant)
        val targetHex = ColorHexCodec.canonicalise(req.colorHex)
        return performHttp("listFilaments") { api.listFilaments() }.flatMap { list ->
            // SpoolmanDB import: also dedup against the LIVE list — the
            // in-memory cache above can be stale when the same external
            // filament was imported elsewhere (e.g. via the Spoolman web UI)
            // since our last refresh. Exact external_id beats the fuzzy
            // matcher; backfill the cache (prependFilament is id-deduped) so
            // subsequent calls take the early shortcut above.
            if (externalId != null) {
                list.firstOrNull { it.external_id == externalId }?.let { live ->
                    android.util.Log.d(
                        "SpoolmanRepo",
                        "external filament live-list match hit: id=${live.id} externalId=$externalId",
                    )
                    prependFilament(live)
                    return@flatMap SpoolmanOutcome.Success(Resolved(live, wasCreatedFresh = false))
                }
            }
            val match = list.firstOrNull { f ->
                if (f.vendor?.id != vendorId) return@firstOrNull false
                if (!(f.material ?: "").equals(materialName, ignoreCase = true)) return@firstOrNull false
                if (ColorHexCodec.canonicalise(f.color_hex) != targetHex) return@firstOrNull false
                // Match variant from extra.variant only. filament.name is the
                // full display name ("Polymaker PLA Matte"), not the variant.
                // Variant comparison treats null/blank as equivalent and is
                // case-insensitive (FR-U6b-Δ-4).
                val existingVariant = canonVariant(decodeJsonString(f.extra?.get("variant")))
                when {
                    existingVariant == null && variantNormalised == null -> true
                    existingVariant == null || variantNormalised == null -> false
                    else -> existingVariant.equals(variantNormalised, ignoreCase = true)
                }
            }
            if (match != null) {
                android.util.Log.d(
                    "SpoolmanRepo",
                    "filament match hit: id=${match.id} name=${match.name} variant=$variantNormalised " +
                        "existingVariant=${canonVariant(decodeJsonString(match.extra?.get("variant")))} " +
                        "colorHex(target=$targetHex existing=${ColorHexCodec.canonicalise(match.color_hex)})",
                )
                SpoolmanOutcome.Success(Resolved(match, wasCreatedFresh = false))
            } else {
                val extras = variantNormalised?.let { mapOf("variant" to GSON.toJson(it)) }
                val filamentName = req.name.trim().takeIf { it.isNotEmpty() }
                android.util.Log.d(
                    "SpoolmanRepo",
                    "createFilament: name=$filamentName variant=$variantNormalised extras=$extras",
                )
                executeWithExtraFieldsBootstrap {
                    performHttp("createFilament") {
                        api.createFilament(
                            CreateFilamentRequest(
                                name = filamentName,
                                vendor_id = vendorId,
                                material = materialName,
                                color_hex = req.colorHex,
                                settings_extruder_temp = req.tempRanges.extruderMin,
                                settings_bed_temp = req.tempRanges.bedMin,
                                density = req.expanderOverrides.density
                                    ?: MaterialPresetSource.densityFor(materialName),
                                // diameterMm (SpoolmanDB import) behaves like an
                                // explicit override: form overrides win, then the
                                // external value, then the 1.75mm default.
                                diameter = req.expanderOverrides.diameter
                                    ?: req.diameterMm?.toFloat()
                                    ?: MaterialPresetSource.DEFAULT_DIAMETER_MM,
                                weight = req.expanderOverrides.weight
                                    ?: MaterialPresetSource.DEFAULT_FULL_SPOOL_WEIGHT_G,
                                spool_weight = req.expanderOverrides.spoolWeight,
                                price = req.expanderOverrides.price,
                                extra = extras,
                                external_id = externalId,
                            ),
                        )
                    }.also { outcome -> if (outcome is SpoolmanOutcome.Success) prependFilament(outcome.data) }
                        .map { filament -> Resolved(filament, wasCreatedFresh = true) }
                }
            }
        }
    }

    internal suspend fun createSpoolStep(
        api: SpoolmanApi,
        filament: SpoolmanFilament,
        spoolPrice: Float? = null,
        spoolWeight: Float? = null,
    ): SpoolmanOutcome<SpoolmanSpool> {
        return performHttp("createSpool") {
            api.createSpool(
                CreateSpoolRequest(
                    filament_id = filament.id,
                    price = spoolPrice,
                    spool_weight = spoolWeight,
                    extra = null,
                ),
            )
        }
    }

    // [emptyBody]: what a success with no body means (Spoolman's 204 on tag
    // unlink). Null: an empty body is a ParseError, as for every JSON call.
    private suspend inline fun <T> performHttp(
        label: String,
        emptyBody: T? = null,
        crossinline block: suspend () -> Response<T>,
    ): SpoolmanOutcome<T> = withContext(ioDispatcher) {
        try {
            val response = block()
            when {
                !response.isSuccessful -> {
                    val message = runCatching { response.errorBody()?.string()?.take(200) }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?: response.message().ifBlank { "HTTP ${response.code()}" }
                    httpError(response.code(), message)
                }
                response.body() == null && emptyBody != null -> {
                    _connectivity.value = ConnectivityState.Reachable
                    SpoolmanOutcome.Success(emptyBody)
                }
                response.body() == null ->
                    SpoolmanOutcome.ParseError(IllegalStateException("empty body for $label"))
                else -> {
                    _connectivity.value = ConnectivityState.Reachable
                    SpoolmanOutcome.Success(response.body()!!)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: JsonSyntaxException) {
            SpoolmanOutcome.ParseError(e)
        } catch (e: JsonParseException) {
            SpoolmanOutcome.ParseError(e)
        } catch (e: IOException) {
            _connectivity.value = ConnectivityState.Unreachable(
                e.message?.takeIf { it.isNotBlank() }
                    ?: e::class.simpleName
                    ?: "Network error",
            )
            SpoolmanOutcome.NetworkError(e)
        }
    }

    /**
     * [performHttp]'s header-aware sibling: returns the raw retrofit
     * [Response] so callers can read response headers (e.g. the
     * `x-total-count` total-count header of the external filament search).
     * Error semantics match [performHttp]; a body-less success is always a
     * ParseError here (call [performHttp] with its [emptyBody] parameter
     * when an empty body is meaningful).
     */
    private suspend inline fun <T> performHttpResponse(
        label: String,
        crossinline block: suspend () -> Response<T>,
    ): SpoolmanOutcome<Response<T>> = withContext(ioDispatcher) {
        try {
            val response = block()
            when {
                !response.isSuccessful -> {
                    val message = runCatching { response.errorBody()?.string()?.take(200) }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?: response.message().ifBlank { "HTTP ${response.code()}" }
                    httpError(response.code(), message)
                }
                response.body() == null ->
                    SpoolmanOutcome.ParseError(IllegalStateException("empty body for $label"))
                else -> {
                    _connectivity.value = ConnectivityState.Reachable
                    SpoolmanOutcome.Success(response)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: JsonSyntaxException) {
            SpoolmanOutcome.ParseError(e)
        } catch (e: JsonParseException) {
            SpoolmanOutcome.ParseError(e)
        } catch (e: IOException) {
            _connectivity.value = ConnectivityState.Unreachable(
                e.message?.takeIf { it.isNotBlank() }
                    ?: e::class.simpleName
                    ?: "Network error",
            )
            SpoolmanOutcome.NetworkError(e)
        }
    }

    private fun httpError(code: Int, message: String): SpoolmanOutcome<Nothing> {
        _connectivity.value = ConnectivityState.Reachable
        return SpoolmanOutcome.HttpError(code, message)
    }

    private fun urlNotConfigured(): SpoolmanOutcome<Nothing> {
        _connectivity.value = ConnectivityState.Unknown
        return SpoolmanOutcome.NetworkError(UrlNotConfiguredException())
    }

    private fun invalidArg(reason: String): SpoolmanOutcome<Nothing> {
        return SpoolmanOutcome.NetworkError(IllegalArgumentException(reason))
    }

    private fun replaceSpoolInCache(spool: SpoolmanSpool) {
        val id = spool.id ?: return
        _spools.value = listOf(spool) + _spools.value.filter { it.id != id }
    }

    private fun prependSpool(spool: SpoolmanSpool) {
        val id = spool.id
        _spools.value = listOf(spool) +
            if (id == null) _spools.value else _spools.value.filter { it.id != id }
    }

    private fun prependVendor(vendor: SpoolmanVendor) {
        val id = vendor.id
        _vendors.value = listOf(vendor) +
            if (id == null) _vendors.value else _vendors.value.filter { it.id != id }
    }

    private fun prependFilament(filament: SpoolmanFilament) {
        _filaments.value = listOf(filament) + _filaments.value.filter { it.id != filament.id }
    }

    private fun replaceFilamentInCache(filament: SpoolmanFilament) {
        _filaments.value = _filaments.value.map { if (it.id == filament.id) filament else it }
    }

    /**
     * Trims a variant string and treats blank as null. Used in the filament
     * matcher so `null`, `""`, and `"  "` all collapse to the same bucket.
     */
    private fun canonVariant(raw: String?): String? =
        raw?.trim()?.takeIf { it.isNotBlank() }

    /**
     * Spoolman returns extra `text` fields as JSON-encoded strings (`"matte"`).
     * Strip the wrapping quotes if present and return null for empty values.
     */
    private fun decodeJsonString(raw: String?): String? {
        if (raw.isNullOrEmpty()) return null
        val unwrapped = if (raw.length >= 2 && raw.startsWith("\"") && raw.endsWith("\"")) {
            raw.substring(1, raw.length - 1)
        } else {
            raw
        }
        return unwrapped.takeIf { it.isNotBlank() }
    }

    private companion object {
        val GSON = Gson()

        // Native picked, server older than 0.27 (no fallback since U29 S12e).
        const val NATIVE_NEEDS_0_27 = "Spoolman native tags need Spoolman 0.27 or newer. Select Card UIDs in Settings."
    }
}

class UrlNotConfiguredException : IOException("Spoolman URL not configured")

/** U29: Native tags picked, but this session couldn't learn the server's
 *  version, so it can't tell whether native tags exist there. */
class VersionUnknownException : IOException("Couldn't check the Spoolman version. Try again.")

/**
 * `/api/v1/external/filament/search` shipped in Spoolman 0.26.0 (offset
 * paging in 0.27.0). Gate: parsed (major, minor, patch) ≥ (0, 26, 0).
 * A null receiver, a null/blank version, or anything that doesn't parse as
 * a clean dotted numeric triple (pre-releases like "0.26.0-beta" included)
 * fails closed → false.
 */
fun SpoolmanInfo?.supportsExternalDbSearch(): Boolean {
    if (this == null) return false
    val parts = version?.trim()?.split('.') ?: return false
    if (parts.size != 3) return false
    val major = parts[0].toIntOrNull() ?: return false
    val minor = parts[1].toIntOrNull() ?: return false
    if (parts[2].toIntOrNull() == null) return false
    return when {
        major != 0 -> major > 0
        minor != 26 -> minor > 26
        else -> true
    }
}
