package io.github.fluxism.wattwatch.shizuku

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class AppPolicyState(
    val packageName: String,
    val uid: Int,
    val userId: Int,
    val standbyBucket: Int,
    val runAnyInBackgroundMode: Int,
    val wakeLockMode: Int,
    val isUserWhitelisted: Boolean,
    val isSystemWhitelisted: Boolean,
    val isSuspended: Boolean,
) : Parcelable {
    companion object {
        const val MODE_ALLOWED = 0
        const val MODE_IGNORED = 1
        const val MODE_ERRORED = 2
        const val MODE_DEFAULT = 3
        const val MODE_UNKNOWN = -1

        const val OP_WAKE_LOCK = 40
        const val OP_RUN_IN_BACKGROUND = 63
        const val OP_RUN_ANY_IN_BACKGROUND = 70

        const val BUCKET_EXEMPTED = 5
        const val BUCKET_ACTIVE = 10
        const val BUCKET_WORKING_SET = 20
        const val BUCKET_FREQUENT = 30
        const val BUCKET_RARE = 40
        const val BUCKET_RESTRICTED = 45
        const val BUCKET_NEVER = 50
    }
}
