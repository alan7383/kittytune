package android.os.storage

class StorageManager private constructor() { fun getUuidForPath(path: java.io.File) = UUID_DEFAULT; companion object { val UUID_DEFAULT: java.util.UUID = java.util.UUID.fromString("41217664-9172-527a-b3d5-edabb50a7d69") } }
