package com.nice.mm.runtime.host.monet;

import com.nice.mm.core.host.HostProfile;

/** Immutable per-generation roles. IDs overlap across builds; never accept their union. */
final class MonetResources {
    final boolean modern;
    final int layoutRoot, standaloneChat, chatBody, textBubble, chatBackground, backgroundMask;
    final int footerButton, footerInput, appPanel, gallery, editorColor, editorRing;
    final int meRoot, meList, storyBackdrop, profileBody, profileRoot, actionIcon, actionLabel;
    final int profileButton, profileAltButton, menuLabel, menuList, mallBanner;
    final int cursor, cursorSibling, voiceBody, voicePanel, voiceRoot;
    final int card, packet, packetBack, packetFront, transferTitle, transferDetail, packetTitle, packetDetail;
    final int incoming, outgoing, incomingLight, incomingDark, outgoingLight, outgoingDark;
    final int backgroundLight, backgroundDark, surfaceLight, surfaceDark, storyLight, storyDark, menuPatch;

    MonetResources(HostProfile profile) {
        modern = switch (profile) {
            case V8078_3180 -> false;
            case V8080_3220 -> true;
            default -> throw new IllegalArgumentException("Unknown Monet host");
        };
        layoutRoot = modern ? 0x7f0a0f6e : 0x7f0a0f67;
        standaloneChat = modern ? 0x7f0a490e : 0x7f0a49c5;
        chatBody = modern ? 0x7f0a0f7a : 0x7f0a0f73;
        textBubble = modern ? 0x7f0a0f7e : 0x7f0a0f77;
        chatBackground = modern ? 0x7f0a0f6d : 0x7f0a0f66;
        backgroundMask = modern ? 0x7f0a0856 : 0x7f0a0867;
        footerButton = modern ? 0x7f0a7053 : 0x7f0a7199;
        footerInput = modern ? 0x7f0a1c3e : 0x7f0a1c39;
        appPanel = modern ? 0x7f0a0ef9 : 0x7f0a0ef2;
        gallery = modern ? 0x7f0a17c0 : 0x7f0a17af;
        editorColor = modern ? 0x7f0a0b13 : 0x7f0a0b2b;
        editorRing = modern ? 0x7f0a0b14 : 0x7f0a0b2c;
        meRoot = modern ? 0x7f0a52fa : 0x7f0a5403;
        meList = modern ? 0x7f0a6af4 : 0x7f0a6c40;
        storyBackdrop = modern ? 0x7f0a5497 : 0x7f0a55b9;
        profileBody = modern ? 0x7f0a48fc : 0x7f0a49b3;
        profileRoot = modern ? 0x7f0a48fd : 0x7f0a49b4;
        actionIcon = modern ? 0x7f0a3896 : 0x7f0a38f8;
        actionLabel = modern ? 0x7f0a67f7 : 0x7f0a6943;
        profileButton = modern ? 0x7f0a160a : 0x7f0a15fa;
        profileAltButton = modern ? 0x7f0a5a77 : 0x7f0a5ba2;
        menuLabel = modern ? 0x7f0a480e : 0x7f0a48cc;
        menuList = modern ? 0x7f0a5ac1 : 0x7f0a5bec;
        mallBanner = modern ? 0x7f0a37c7 : 0x7f0a37a8;
        cursor = modern ? 0x7f0a4cd1 : 0x7f0a4dd3;
        cursorSibling = modern ? 0x7f0a4cd5 : 0x7f0a4dd7;
        voiceBody = modern ? 0x7f0a4cd9 : 0x7f0a4ddb;
        voicePanel = modern ? 0x7f0a4cdf : 0x7f0a4de1;
        voiceRoot = modern ? 0x7f0a4cf0 : 0x7f0a4df2;
        card = modern ? 0x7f0a0f74 : 0x7f0a0f6d;
        packet = modern ? 0x7f0a05bb : 0x7f0a05c5;
        packetBack = modern ? 0x7f0a05b6 : 0x7f0a05c0;
        packetFront = modern ? 0x7f0a05b8 : 0x7f0a05c2;
        transferTitle = modern ? 0x7f0a05d6 : 0x7f0a05e0;
        transferDetail = modern ? 0x7f0a05d9 : 0x7f0a05e3;
        packetTitle = modern ? 0x7f0a05b4 : 0x7f0a05be;
        packetDetail = modern ? 0x7f0a05c1 : 0x7f0a05cb;
        incoming = modern ? 0x7f0804ba : 0x7f0804b5;
        outgoing = modern ? 0x7f080542 : 0x7f08053c;
        incomingLight = modern ? 0x7f080465 : 0x7f080460;
        incomingDark = modern ? 0x7f080466 : 0x7f080461;
        outgoingLight = modern ? 0x7f08049a : 0x7f080495;
        outgoingDark = modern ? 0x7f08049c : 0x7f080497;
        backgroundLight = modern ? 0x7f08112a : 0x7f08118a;
        backgroundDark = modern ? 0x7f08112b : 0x7f08118b;
        surfaceLight = modern ? 0x7f080f20 : 0x7f080f80;
        surfaceDark = modern ? 0x7f080f21 : 0x7f080f81;
        storyLight = modern ? 0x7f08112c : 0x7f08118c;
        storyDark = modern ? 0x7f08112d : 0x7f08118d;
        menuPatch = modern ? 0x7f081618 : 0x7f0816c5;
    }
}
