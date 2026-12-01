package dev.twitchpatches.extension.productivity;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;

/** Calls the shared one-period-only ledger hosted by the patched YouTube app. */
final class SharedGateClient {
    static final String AUTHORITY = "com.google.android.youtube.productivitygate";
    static final Uri URI = Uri.parse("content://" + AUTHORITY);
    static final String CLAIM = "claim_shutdown_period";
    static final String REDEEM = "redeem_shutdown_period";
    static final String REPORT = "report";
    static final String PERIOD_ID = "period_id";
    static final String CREDIT_MS = "credit_ms";
    static final String SUCCESS = "success";
    static final String MESSAGE = "message";

    private SharedGateClient() { }

    static Bundle claim(Context context, String report) {
        Bundle request = new Bundle();
        request.putString(REPORT, report);
        return context.getContentResolver().call(URI, CLAIM, null, request);
    }

    static void redeem(Context context, String periodId) {
        Bundle request = new Bundle();
        request.putString(PERIOD_ID, periodId);
        context.getContentResolver().call(URI, REDEEM, null, request);
    }
}
