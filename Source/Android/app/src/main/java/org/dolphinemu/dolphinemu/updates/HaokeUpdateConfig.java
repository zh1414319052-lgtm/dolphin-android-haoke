// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.updates;

import org.dolphinemu.dolphinemu.BuildConfig;

import java.util.Collections;

/**
 * Fixed Haoke Tools signed-update trust pin for Dolphin Emulator (Haoke Edition).
 * Only public identity metadata and pinned Ed25519 public key reside in client code.
 */
final class HaokeUpdateConfig {
    static final String TRUSTED_KEY_ID = "haoke-updates-000ef7a45a5a58d5";
    static final String TRUSTED_PUBLIC_KEY_BASE64 = "+8cSV1C+t+6GipgPi3a2zjZ4T3W/Z+tZDKzzO4tQXOY=";

    private HaokeUpdateConfig() {}

    static HaokeUpdateVerifier.Config create() {
        return new HaokeUpdateVerifier.Config(
                BuildConfig.HAOKE_UPDATE_SOFTWARE_ID,
                BuildConfig.APPLICATION_ID,
                BuildConfig.HAOKE_UPDATE_CHANNEL,
                BuildConfig.HAOKE_CERT_SHA256,
                Collections.singletonMap(TRUSTED_KEY_ID, TRUSTED_PUBLIC_KEY_BASE64)
        );
    }
}
