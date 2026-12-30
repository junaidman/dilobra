package com.duckduckgo.adblocking.api

/** Matches only whole advertising hosts visible to the local VPN. */
interface AppAdNetworkMatcher {
    fun matches(domain: String): Boolean
}
