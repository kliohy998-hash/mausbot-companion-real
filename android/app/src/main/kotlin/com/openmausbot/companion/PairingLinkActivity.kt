package com.openmausbot.companion

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Deep-link trampoline kept only so the manifest entry that
 * `PairingLinkManifestTest` pins (`noHistory`, `excludeFromRecents`,
 * `persistNever`, its own `taskAffinity`) stays intact.
 *
 * Virtual-only build (1.1.2): a physical-computer pairing invite is *not*
 * delivered anywhere. This Activity no longer hands the URL to `Session`,
 * never opens a pairing form and shows no connection state -- it starts
 * [MainActivity] with a sanitized Intent (component and flags only, no data
 * or extras copied from the incoming link, so no credential is persisted in
 * a system-held Intent) and finishes. The virtual computer (Instabox/E2B)
 * is configured on the phone itself.
 */
class PairingLinkActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
        )
        finish()
    }
}
