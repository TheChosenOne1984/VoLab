package de.volab.app.ui.common

import androidx.annotation.StringRes
import de.volab.app.R
import de.volab.app.domain.ai.ExtractionError

@StringRes
fun Throwable.messageRes(): Int = when (this) {
    is ExtractionError.InvalidKey -> R.string.error_invalid_key
    is ExtractionError.Quota -> R.string.error_quota
    is ExtractionError.RateLimited -> R.string.error_rate_limited
    is ExtractionError.NoNetwork -> R.string.error_no_network
    is ExtractionError.Timeout -> R.string.error_timeout
    is ExtractionError.ModelNoImages -> R.string.error_model_no_images
    is ExtractionError.ModelNotFound -> R.string.error_model_not_found
    is ExtractionError.NoPrivateProvider -> R.string.error_no_private_provider
    is ExtractionError.Blocked -> R.string.error_blocked
    is ExtractionError.Server -> R.string.error_server
    is ExtractionError.BadResponse -> R.string.error_bad_response
    else -> R.string.error_generic
}

/**
 * Technical details for the "More" button under an error: HTTP status and the server's own error
 * message, or the exception type. Never contains request data or the API key. Null when the
 * user-facing message already says everything.
 */
fun Throwable.technicalDetail(): String? = when (this) {
    is ExtractionError.Other -> listOfNotNull("HTTP $code", detail).joinToString(": ")
    is ExtractionError.Server -> listOfNotNull("HTTP $code", detail).joinToString(": ")
    is ExtractionError -> null
    else -> listOfNotNull(javaClass.simpleName, message?.take(200)).joinToString(": ")
}
