package com.example.network

object LanProtocol {
    const val VERSION = "1.0"
    const val MULTICAST_GROUP = "224.0.0.167"
    const val MULTICAST_PORT = 53317
    const val DEFAULT_HTTP_PORT = 53317
    const val NSD_SERVICE_TYPE = "_landrop._tcp."
    const val STREAM_BUFFER_BYTES = 64 * 1024 // 64 KB constant streaming chunks (zero OOM on multi-GB files)

    const val PATH_INFO = "/api/landrop/v1/info"
    const val PATH_PREPARE_UPLOAD = "/api/landrop/v1/prepare-upload"
    const val PATH_UPLOAD = "/api/landrop/v1/upload"
    const val PATH_CANCEL = "/api/landrop/v1/cancel"

    const val PATH_WEB_ITEMS = "/api/web/items"
    const val PATH_WEB_DOWNLOAD_PREFIX = "/api/web/download/"
    const val PATH_WEB_UPLOAD = "/api/web/upload"
    const val PATH_WEB_TEXT = "/api/web/text"
}
