package io.github.fluxism.wattwatch.shizuku

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class ProcessSnapshot(
    val pid: Int,
    val uid: Int,
    val processName: String,
    val pkgList: List<String>,
    val importance: Int,
    val totalPssKb: Int,
    val totalPrivateDirtyKb: Int,
    val totalSharedDirtyKb: Int,
) : Parcelable
