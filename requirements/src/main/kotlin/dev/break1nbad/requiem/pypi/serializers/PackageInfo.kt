package dev.break1nbad.requiem.pypi.serializers

import kotlinx.serialization.Serializable

@Serializable
data class PackageInfo(
    val info: Info,
    val releases: Map<String, List<FileInfo>>
)
