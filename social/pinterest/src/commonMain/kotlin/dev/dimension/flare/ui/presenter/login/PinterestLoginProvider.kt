package dev.dimension.flare.ui.presenter.login

import dev.dimension.flare.data.datasource.microblog.handler.UserHandler
import dev.dimension.flare.data.datasource.microblog.loader.UserLoader
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.data.network.pinterest.PINTEREST_COOKIE_PROBES
import dev.dimension.flare.data.network.pinterest.PinterestCookieJar
import dev.dimension.flare.data.network.pinterest.PinterestRequestException
import dev.dimension.flare.data.network.pinterest.PinterestService
import dev.dimension.flare.data.network.pinterest.hasValidPinterestLoginCookies
import dev.dimension.flare.data.network.pinterest.isPinterestWebHost
import dev.dimension.flare.data.network.pinterest.pinterestRootUrl
import dev.dimension.flare.data.platform.PINTEREST_HOST
import dev.dimension.flare.data.platform.PINTEREST_PLATFORM_ID
import dev.dimension.flare.data.platform.PINTEREST_SHORT_LINK_HOST
import dev.dimension.flare.data.platform.PinterestCredential
import dev.dimension.flare.data.platform.PinterestPlatformSpec
import dev.dimension.flare.data.platform.extractPinterestCredentialFromHeader
import dev.dimension.flare.data.platform.validPinterestCookieValue
import dev.dimension.flare.data.repository.AccountService
import dev.dimension.flare.di.koinInject
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.model.PlatformMetadata
import dev.dimension.flare.model.RecommendedInstance
import dev.dimension.flare.ui.model.UiAccount
import dev.dimension.flare.ui.model.UiHandle
import dev.dimension.flare.ui.model.UiInstance
import dev.dimension.flare.ui.model.UiInstanceMetadata
import dev.dimension.flare.ui.model.UiProfile
import dev.dimension.flare.ui.model.UiStrings
import dev.dimension.flare.ui.model.UiText
import dev.dimension.flare.ui.model.mapper.toUiProfile
import io.ktor.client.engine.HttpClientEngine
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.sync.Mutex
import kotlin.time.Clock

private const val LOGIN_ACTION = "login"
private const val FIELD_PINTEREST_SESS = "_pinterest_sess"
private const val FIELD_CSRF_TOKEN = "csrftoken"
private val manualCookieFields = listOf(FIELD_PINTEREST_SESS, FIELD_CSRF_TOKEN)

internal fun interface PinterestAccountSaver {
    suspend fun save(
        account: UiAccount,
        credential: PinterestCredential,
    )
}

internal fun interface PinterestProfileSeeder {
    suspend fun seed(
        accountKey: MicroBlogKey,
        profile: UiProfile,
        proxy: ProxyRef,
    )
}

public data object PinterestLoginProvider : LoginPlatformProvider {
    override val platformId: String = PINTEREST_PLATFORM_ID
    override val metadata: PlatformMetadata
        get() = PinterestPlatformSpec.metadata
    override val detector: PlatformDetector = PinterestPlatformDetector
    override val methods: List<LoginMethodSpec> =
        listOf(
            LoginMethodSpec(
                type = LoginMethodType.WebCookie,
                title = UiStrings.WebCookieLogin,
                priority = 10,
            ),
            LoginMethodSpec(
                type = LoginMethodType.CredentialImport,
                title = UiStrings.ImportSessionCookies,
                priority = 0,
            ),
        )

    private val instance: UiInstance
        get() =
            UiInstance(
                name = metadata.displayName,
                domain = PINTEREST_HOST,
                platformId = platformId,
                platformDisplayName = metadata.displayName,
                platformIcon = metadata.icon,
                description = null,
                iconUrl = null,
                bannerUrl = null,
                usersCount = 0,
            )

    override fun agreementUrl(host: String): String = "https://policy.pinterest.com/terms-of-service"

    override suspend fun recommendInstances(): List<RecommendedInstance> = listOf(RecommendedInstance(instance = instance, priority = 72))

    override suspend fun instanceMetadata(host: String): UiInstanceMetadata =
        UiInstanceMetadata(
            instance = instance,
            rules = persistentMapOf(),
            configuration =
                UiInstanceMetadata.Configuration(
                    registration = UiInstanceMetadata.Configuration.Registration(enabled = false),
                    statuses = UiInstanceMetadata.Configuration.Statuses(0, 0),
                    mediaAttachment = UiInstanceMetadata.Configuration.MediaAttachment(0, 0, persistentListOf()),
                    poll = UiInstanceMetadata.Configuration.Poll(0, 0, 0, 0),
                ),
        )

    override fun createHandler(context: LoginContext): LoginMethodHandler {
        require(isSupportedPinterestLoginHost(context.host)) {
            "Unsupported Pinterest host: ${context.host}"
        }
        return when (context.methodType) {
            LoginMethodType.WebCookie -> PinterestWebCookieLoginHandler(context)
            LoginMethodType.CredentialImport -> PinterestCookieImportLoginHandler(context)
            else -> throw IllegalArgumentException("Unsupported Pinterest login method: ${context.methodType}")
        }
    }
}

internal data object PinterestPlatformDetector : PlatformDetector {
    override val priority: Int = 110

    override suspend fun detect(host: String): NodeDetection? =
        if (isSupportedPinterestLoginHost(host)) {
            NodeDetection(
                host = PINTEREST_HOST,
                software = "Pinterest",
                compatibleMode = false,
            )
        } else {
            null
        }
}

internal fun isSupportedPinterestLoginHost(host: String): Boolean {
    val clean = host.trim().trimEnd('.').lowercase()
    return isPinterestWebHost(clean) || clean == PINTEREST_SHORT_LINK_HOST
}

internal class PinterestWebCookieLoginHandler(
    private val context: LoginContext,
    private val accountSaver: PinterestAccountSaver? = null,
    private val profileSeeder: PinterestProfileSeeder? = null,
    private val engine: HttpClientEngine? = null,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : LoginMethodHandler {
    private val accountService: AccountService by koinInject()
    private val verificationMutex = Mutex()
    private val mutableState = MutableStateFlow(viewState())
    private val mutableEffects = MutableSharedFlow<LoginEffect>(extraBufferCapacity = 1)

    override val state: StateFlow<LoginFlowState> = mutableState.asStateFlow()
    override val effects: Flow<LoginEffect> = mutableEffects

    override fun updateField(
        id: String,
        value: String,
    ) = Unit

    override suspend fun perform(actionId: String) {
        if (actionId != LOGIN_ACTION || mutableState.value.loading) return
        mutableEffects.emit(
            LoginEffect.OpenWebCookieLogin(
                url = "https://$PINTEREST_HOST/login/",
                probes = PINTEREST_COOKIE_PROBES,
            ),
        )
    }

    override suspend fun checkCookies(snapshot: LoginCookieSnapshot): Boolean {
        if (mutableState.value.loading) return false
        val currentMillis = now()
        val jar = PinterestCookieJar.fromLoginSnapshot(snapshot, currentMillis)
        val rootCookies = jar.cookieMapFor(pinterestRootUrl, currentMillis)
        if (!hasValidPinterestLoginCookies(rootCookies)) {
            return false
        }
        val credential =
            jar.toCredentialOrNull(
                userAgent = snapshot.userAgent,
                nowEpochMillis = currentMillis,
            ) ?: return false

        if (!verificationMutex.tryLock()) return false
        try {
            mutableState.value = viewState(loading = true)
            verifyAndPersistPinterestSession(
                initialCredential = credential,
                context = context,
                proxy = context.proxy,
                accountSaver = accountSaver ?: defaultAccountSaver(accountService),
                profileSeeder = profileSeeder ?: defaultProfileSeeder(),
                engine = engine,
                now = now,
            )
            context.onSuccess()
            return true
        } catch (cancelled: CancellationException) {
            mutableState.value = viewState()
            throw cancelled
        } catch (error: Exception) {
            mutableState.value = viewState(error = formatPinterestLoginError(error))
            return true
        } finally {
            verificationMutex.unlock()
        }
    }

    override fun canResume(value: String): Boolean =
        value.isNotBlank() &&
            extractPinterestCredentialFromHeader(
                rawCookieHeader = value,
                allowMissingAuthFlag = false,
                nowEpochMillis = now(),
            ) != null

    override suspend fun resume(value: String) {
        if (mutableState.value.loading) return
        val credential =
            extractPinterestCredentialFromHeader(
                rawCookieHeader = value,
                allowMissingAuthFlag = false,
                nowEpochMillis = now(),
            )
        if (credential == null) {
            mutableState.value = viewState(error = "Pinterest login requires an authenticated session (_auth=1).")
            return
        }
        if (!verificationMutex.tryLock()) return
        try {
            mutableState.value = viewState(loading = true)
            verifyAndPersistPinterestSession(
                initialCredential = credential,
                context = context,
                proxy = context.proxy,
                accountSaver = accountSaver ?: defaultAccountSaver(accountService),
                profileSeeder = profileSeeder ?: defaultProfileSeeder(),
                engine = engine,
                now = now,
            )
            context.onSuccess()
        } catch (cancelled: CancellationException) {
            mutableState.value = viewState()
            throw cancelled
        } catch (error: Exception) {
            mutableState.value = viewState(error = formatPinterestLoginError(error))
        } finally {
            verificationMutex.unlock()
        }
    }

    override fun clear() {
        mutableState.value = viewState()
    }

    private fun viewState(
        loading: Boolean = false,
        error: String? = null,
    ): LoginFlowState =
        LoginFlowState(
            actions =
                listOf(
                    LoginAction(
                        id = LOGIN_ACTION,
                        label = UiStrings.Login,
                        enabled = !loading,
                    ),
                ),
            loading = loading,
            error = error,
        )
}

internal class PinterestCookieImportLoginHandler(
    private val context: LoginContext,
    private val accountSaver: PinterestAccountSaver? = null,
    private val profileSeeder: PinterestProfileSeeder? = null,
    private val engine: HttpClientEngine? = null,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : LoginMethodHandler {
    private val accountService: AccountService by koinInject()
    private val verificationMutex = Mutex()
    private val inputs = mutableMapOf<String, String>()
    private val mutableState = MutableStateFlow(formState())

    override val state: StateFlow<LoginFlowState> = mutableState.asStateFlow()
    override val effects: Flow<LoginEffect> = emptyFlow()

    private val isReadyToSubmit: Boolean
        get() {
            val sessInput = inputs[FIELD_PINTEREST_SESS]?.trim().orEmpty()
            val csrfInput = inputs[FIELD_CSRF_TOKEN]?.trim().orEmpty()
            return (sessInput.isNotEmpty() && csrfInput.isNotEmpty()) ||
                (sessInput.contains("_pinterest_sess=") && sessInput.contains("csrftoken="))
        }

    override fun updateField(
        id: String,
        value: String,
    ) {
        if (id !in manualCookieFields || mutableState.value.loading) return
        inputs[id] = value
        mutableState.value = formState()
    }

    override suspend fun perform(actionId: String) {
        if (actionId != LOGIN_ACTION || mutableState.value.loading || !isReadyToSubmit) return
        val sessInput = inputs[FIELD_PINTEREST_SESS]?.trim().orEmpty()
        val csrfInput = inputs[FIELD_CSRF_TOKEN]?.trim().orEmpty()

        val credential =
            if (sessInput.contains('=') && sessInput.contains(';')) {
                extractPinterestCredentialFromHeader(
                    rawCookieHeader = sessInput,
                    allowMissingAuthFlag = true,
                    nowEpochMillis = now(),
                )
            } else {
                if (!validPinterestCookieValue(sessInput)) {
                    mutableState.value = formState(error = "Check the value of $FIELD_PINTEREST_SESS.")
                    return
                }
                if (!validPinterestCookieValue(csrfInput)) {
                    mutableState.value = formState(error = "Check the value of $FIELD_CSRF_TOKEN.")
                    return
                }
                extractPinterestCredentialFromHeader(
                    rawCookieHeader = "_auth=1; _pinterest_sess=$sessInput; csrftoken=$csrfInput",
                    allowMissingAuthFlag = true,
                    nowEpochMillis = now(),
                )
            }

        if (credential == null) {
            mutableState.value = formState(error = "Check your Pinterest _pinterest_sess and csrftoken cookies.")
            return
        }

        if (!verificationMutex.tryLock()) return
        try {
            mutableState.value = formState(loading = true)
            verifyAndPersistPinterestSession(
                initialCredential = credential,
                context = context,
                proxy = context.proxy,
                accountSaver = accountSaver ?: defaultAccountSaver(accountService),
                profileSeeder = profileSeeder ?: defaultProfileSeeder(),
                engine = engine,
                now = now,
            )
        } catch (cancelled: CancellationException) {
            mutableState.value = formState()
            throw cancelled
        } catch (error: Exception) {
            mutableState.value = formState(error = formatPinterestLoginError(error))
            return
        } finally {
            verificationMutex.unlock()
        }
        clear()
        context.onSuccess()
    }

    override fun canResume(value: String): Boolean = false

    override suspend fun resume(value: String) = Unit

    override fun clear() {
        inputs.clear()
        mutableState.value = formState()
    }

    override fun close() = clear()

    private fun formState(
        loading: Boolean = false,
        error: String? = null,
    ): LoginFlowState =
        LoginFlowState(
            fields =
                manualCookieFields.map { fieldName ->
                    LoginField(
                        id = fieldName,
                        type = LoginFieldType.PasswordInput,
                        label = UiText.Raw(fieldName),
                        value = inputs[fieldName].orEmpty(),
                    )
                },
            actions =
                listOf(
                    LoginAction(
                        id = LOGIN_ACTION,
                        label = UiStrings.Login,
                        enabled = !loading && isReadyToSubmit,
                    ),
                ),
            loading = loading,
            error = error,
        )
}

private fun defaultAccountSaver(accountService: AccountService): PinterestAccountSaver =
    PinterestAccountSaver { account, credential ->
        accountService.addAccount(
            account = account,
            credential = credential,
            serializer = PinterestCredential.serializer(),
        )
    }

private fun defaultProfileSeeder(): PinterestProfileSeeder =
    PinterestProfileSeeder { _, profile, proxy ->
        runCatching {
            val noopLoader =
                object : UserLoader {
                    override suspend fun userByHandleAndHost(uiHandle: UiHandle): UiProfile = profile

                    override suspend fun userById(id: String): UiProfile = profile
                }
            UserHandler(
                host = PINTEREST_HOST,
                loader = noopLoader,
                proxy = proxy,
            ).updateUser(profile)
        }
    }

private suspend fun verifyAndPersistPinterestSession(
    initialCredential: PinterestCredential,
    context: LoginContext,
    proxy: ProxyRef,
    accountSaver: PinterestAccountSaver,
    profileSeeder: PinterestProfileSeeder,
    engine: HttpClientEngine?,
    now: () -> Long,
) {
    val credentialState = MutableStateFlow(initialCredential)
    val service =
        PinterestService(
            credentialFlow = credentialState,
            onCredentialRefreshed = { previous, refreshed ->
                credentialState.compareAndSet(previous, refreshed)
            },
            proxy = proxy,
            now = now,
            engine = engine,
        )
    val viewer = service.verifyViewerSession()
    val viewerId =
        requireNotNull(viewer.id?.trim()?.takeIf(String::isNotEmpty)) {
            "Pinterest did not return a valid account ID."
        }
    val accountKey = MicroBlogKey(id = viewerId, host = PINTEREST_HOST)
    context.requireReloginAccount(accountKey)
    val viewerProfile = viewer.toUiProfile(accountKey)
    check(viewerProfile.key == accountKey) {
        "Pinterest viewer profile key mismatch: expected $accountKey, got ${viewerProfile.key}"
    }
    val finalCredential =
        credentialState.value.copy(
            username = viewer.username?.trim()?.takeIf(String::isNotEmpty) ?: credentialState.value.username,
        )
    accountSaver.save(
        account =
            UiAccount(
                accountKey = accountKey,
                platformId = PINTEREST_PLATFORM_ID,
            ),
        credential = finalCredential,
    )
    profileSeeder.seed(
        accountKey = accountKey,
        profile = viewerProfile,
        proxy = ProxyRef.forAccount(accountKey),
    )
}

private fun formatPinterestLoginError(error: Exception): String =
    when (error) {
        is PinterestRequestException -> {
            error.message ?: "Unable to verify Pinterest session."
        }

        is ReloginAccountMismatchException -> {
            "Sign in to the same Pinterest account to reconnect it."
        }

        else -> {
            if (error.message == "This account belongs to another platform") {
                "This account is already connected through another platform in Flare."
            } else {
                "Flare could not verify or save this Pinterest session."
            }
        }
    }
