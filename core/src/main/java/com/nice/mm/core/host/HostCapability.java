package com.nice.mm.core.host;

/** Compatibility contracts, distinct from the lifecycle of lazily leased host services. */
public enum HostCapability {
    /** Existing version-bound adapters; their individual signatures remain migration work. */
    LEGACY_CONTRACTS("host.legacy_contracts"),
    DIRECTORY("host.directory.v1"),
    DEX("host.dex.v1"),
    HOME_BAR_RENDER("host.home_bar_render.v1"),
    GAME_EMOJI_SEND("host.game_emoji_send.v1");

    private final String id;
    HostCapability(String id) { this.id = id; }
    public String id() { return id; }
}
