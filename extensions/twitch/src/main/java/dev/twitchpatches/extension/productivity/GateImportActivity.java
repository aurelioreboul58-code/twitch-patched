package dev.twitchpatches.extension.productivity;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Selects the small aShell text report and asks the YouTube ledger to reserve its latest period. */
public final class GateImportActivity extends Activity {
    private static final int PICK_REPORT = 73;
    private static final int MAX_REPORT_BYTES = 128 * 1_024;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain");
        startActivityForResult(picker, PICK_REPORT);
    }

    @Override @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_REPORT || resultCode != RESULT_OK || data == null || data.getData() == null) {
            finish();
            return;
        }
        final String report;
        try {
            report = readText(data.getData());
        } catch (IOException error) {
            show("Lecture du fichier impossible.");
            finish();
            return;
        }

        final Bundle response;
        try {
            response = SharedGateClient.claim(this, report);
        } catch (RuntimeException error) {
            show("YouTube doit rester installé pour vérifier ce rapport.");
            finish();
            return;
        }
        if (response == null || !response.getBoolean(SharedGateClient.SUCCESS, false)) {
            show(response == null ? "Le registre YouTube est indisponible." :
                    response.getString(SharedGateClient.MESSAGE, "Import refusé."));
            finish();
            return;
        }

        String periodId = response.getString(SharedGateClient.PERIOD_ID, "");
        long creditMillis = response.getLong(SharedGateClient.CREDIT_MS, 0);
        if (periodId.isEmpty() || creditMillis <= 0) {
            show("Le quota reçu est invalide.");
            finish();
            return;
        }
        boolean newlyGranted = ProductivityRuntime.grantQuota(periodId, creditMillis);
        try {
            SharedGateClient.redeem(this, periodId);
        } catch (RuntimeException ignored) {
            // The local period id prevents duplicate credit; confirming can be retried on the next import.
        }
        if (newlyGranted) show("Quota Twitch ajouté : " + creditMillis / 60_000L + " min.");
        else show("Cette période est déjà comptée pour Twitch.");
        finish();
    }

    private String readText(Uri uri) throws IOException {
        try (InputStream input = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (input == null) throw new IOException("No input");
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (output.size() + read > MAX_REPORT_BYTES) throw new IOException("Too large");
                output.write(buffer, 0, read);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private void show(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }
}
