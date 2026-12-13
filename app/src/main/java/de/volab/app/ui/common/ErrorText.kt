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
