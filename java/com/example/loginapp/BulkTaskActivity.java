package com.example.loginapp;
import android.content.*;
import android.os.*;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.annotation.NonNull;
import android.util.Log;
import com.google.firebase.firestore.*;
import java.util.*;
public class BulkTaskActivity extends AppCompatActivity {
 private static final String PREFS="verdi_prefs", KEY_ACCEPTED_TX_IDS="accepted_tx_ids_set", KEY_ACTIVE_TX="active_txid", KEY_PHASE_PREFIX="tx_phase_", KEY_STATUS_PREFIX="tx_status_", TAG="BulkTask";
 private long transactionId; private boolean completedFlowStarted; private BulkRouteScreen screen;
 @Override protected void onCreate(Bundle state){super.onCreate(state); transactionId=getIntent().getLongExtra("transaction_id",0); if(transactionId<=0){finish();return;} getSharedPreferences(PREFS,MODE_PRIVATE).edit().putLong(KEY_ACTIVE_TX,transactionId).apply(); screen=new BulkRouteScreen(this,transactionId,()->finishTaskAndGoHome("bulk_complete"));}
 @Override public void onBackPressed(){if(screen!=null&&screen.dismissSheet())return;super.onBackPressed();}
 @Override protected void onResume(){super.onResume();if(screen!=null)screen.refresh();}
 @Override protected void onDestroy(){if(screen!=null)screen.close();super.onDestroy();}
    private void removeTxFromLocal(long txId) {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);

        HashSet<String> set = new HashSet<>(
                sp.getStringSet(KEY_ACCEPTED_TX_IDS, new HashSet<>())
        );
        set.remove(String.valueOf(txId));
        sp.edit().putStringSet(KEY_ACCEPTED_TX_IDS, set).apply();

        long active = sp.getLong(KEY_ACTIVE_TX, 0L);
        if (active == txId) sp.edit().putLong(KEY_ACTIVE_TX, 0L).apply();
    }

    private void clearFcmAssignmentTrigger() {
        long driverId = AuthPrefs.driverId(this);
        if (driverId <= 0) return;

        DocumentReference ref = FirebaseFirestore.getInstance()
                .collection("drivers")
                .document(String.valueOf(driverId));

        Map<String, Object> u = new HashMap<>();
        ref.set(u, SetOptions.merge());
    }

    private void markTransactionCompleted(long txId) {
        long driverId = AuthPrefs.driverId(this);
        if (driverId <= 0) return;

        FirebaseFirestore db = FirebaseFirestore.getInstance();
        DocumentReference ref = db.collection("drivers").document(String.valueOf(driverId));

        db.runTransaction(tr -> {
            Map<String, Object> upd = new HashMap<>();
            tr.set(ref, upd, SetOptions.merge());
            return null;
        }).addOnFailureListener(e -> Log.e(TAG, "markTransactionCompleted failed txId=" + txId, e));
    }

    private void clearLocalPhase(long txId) {
        if (txId <= 0) return;
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        sp.edit()
                .remove(KEY_PHASE_PREFIX + txId)
                .remove(KEY_STATUS_PREFIX + txId)
                .apply();
    }

    private void finishTaskAndGoHome(@NonNull String reason) {
        if (completedFlowStarted) return;
        completedFlowStarted = true;

        clearLocalPhase(transactionId);
        removeTxFromLocal(transactionId);
        markTransactionCompleted(transactionId);
        clearFcmAssignmentTrigger();

        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;

            Toast.makeText(this, "Task Completed", Toast.LENGTH_SHORT).show();

            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                Intent home = new Intent(BulkTaskActivity.this, HomeActivity.class);
                home.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(home);
                finish();
            }, 350);
        });
    }

}
