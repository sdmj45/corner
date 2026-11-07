package com.thecorner.presentation.ai

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.thecorner.R
import com.thecorner.domain.ai.AiError
import com.thecorner.domain.ai.UsagePeriod

/**
 * Message utilisateur pour chaque cause d'échec de l'assistant.
 *
 * Chaque cause a son message, parce que chacune appelle une réaction
 * différente : patienter une minute, attendre demain, corriger la clé,
 * reformuler, ou ne rien faire du tout. Un message générique laisserait
 * l'utilisateur sans la moindre idée de quoi faire ensuite.
 *
 * Aucun de ces messages ne laisse entendre qu'une option payante existerait.
 */
@Composable
fun AiError.userMessage(): String = when (this) {
    is AiError.RateLimitPerMinute -> retryAfterSeconds
        ?.let { stringResource(R.string.ai_error_rate_minute_retry, it.toInt()) }
        ?: stringResource(R.string.ai_error_rate_minute)

    is AiError.TokenLimitPerMinute -> stringResource(R.string.ai_error_tokens)

    AiError.DailyQuotaExhausted -> stringResource(R.string.ai_error_daily)

    is AiError.LocalLimitReached -> when (period) {
        UsagePeriod.MINUTE -> stringResource(R.string.ai_error_local_minute, limit)
        UsagePeriod.DAY -> stringResource(R.string.ai_error_local_day, limit)
    }

    AiError.InvalidApiKey -> stringResource(R.string.ai_error_invalid_key)
    AiError.NotConfigured -> stringResource(R.string.ai_state_missing_key_body)
    AiError.Disabled -> stringResource(R.string.ai_state_disabled_body)
    AiError.Network -> stringResource(R.string.ai_error_network)
    AiError.Timeout -> stringResource(R.string.ai_error_timeout)
    AiError.HostUnreachable -> stringResource(R.string.ai_error_host)
    is AiError.ServiceUnavailable ->
        stringResource(R.string.ai_error_service, statusCode).withDetail(detail)
    is AiError.ModelUnavailable ->
        stringResource(R.string.ai_error_model, model).withDetail(detail)
    AiError.MalformedResponse -> stringResource(R.string.ai_error_malformed)
    is AiError.Unsupported -> stringResource(R.string.ai_error_unsupported).withDetail(detail)
    is AiError.Unexpected -> stringResource(R.string.ai_error_unexpected, reason)
}

/**
 * Appends the service's own explanation beneath our message.
 *
 * Kept visible deliberately. A message of ours alone — "model unavailable" —
 * leaves the user with nothing to report and nothing to act on; the service's
 * sentence usually names the actual cause.
 */
private fun String.withDetail(detail: String?): String =
    if (detail.isNullOrBlank()) this else "$this\n\n$detail"
