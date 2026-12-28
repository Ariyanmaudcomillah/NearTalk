package com.example.navigation

object Screen {
    const val ROUTE_SPLASH = "splash"
    const val ROUTE_WELCOME = "welcome"
    const val ROUTE_PROFILE_SETUP = "profile_setup"
    const val ROUTE_PROFILE_EDIT = "profile_edit"
    const val ROUTE_HOME = "home"
    const val ROUTE_NEARBY = "nearby"
    const val ROUTE_CALLS = "calls"
    const val ROUTE_SETTINGS = "settings"
    const val ROUTE_CONNECTIONS = "connections"
    const val ROUTE_RADAR = "radar"
    const val ROUTE_FIND_FRIEND = "find_friend/{peerId}"
    const val ROUTE_WATCH_TOGETHER = "watch_together/{peerId}"
    const val ROUTE_LOCATION_MAP = "location_map?peerId={peerId}&messageId={messageId}"
    const val ROUTE_FAST_SHARE = "fast_share?mode={mode}&peerId={peerId}"
    const val ROUTE_CHAT_DETAIL = "chat/{peerId}"
    const val ROUTE_ONLINE = "online"

    fun chatDetailRoute(peerId: String): String = "chat/$peerId"
    fun findFriendRoute(peerId: String = "pick"): String = "find_friend/$peerId"
    fun watchTogetherRoute(peerId: String): String = "watch_together/$peerId"
    fun fastShareRoute(mode: String = "hub", peerId: String = ""): String =
        "fast_share?mode=$mode&peerId=$peerId"
    fun locationMapRoute(peerId: String, messageId: String? = null): String =
        if (messageId.isNullOrBlank()) {
            "location_map?peerId=$peerId"
        } else {
            "location_map?peerId=$peerId&messageId=$messageId"
        }
}
