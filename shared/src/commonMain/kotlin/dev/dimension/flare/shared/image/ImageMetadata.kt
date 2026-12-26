package dev.dimension.flare.shared.image


public data class ImageMetadata(
    public val width: Int,
    public val height: Int,
    public val orientation: Int = 1,
    public val animated: Boolean = false,
)

public expect fun imageMetadata(bytes: ByteArray): ImageMetadata?
