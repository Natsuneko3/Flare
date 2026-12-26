package dev.dimension.flare.common


public expect class FileItem {
    public suspend fun readBytes(): ByteArray

    public suspend fun uploadMedia(): UploadMedia

    public val name: String?
    public val type: FileType
    public val mimeType: String?
}
