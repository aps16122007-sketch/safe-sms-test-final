package com.example.safesmstest;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import java.util.concurrent.TimeUnit;

/**
 * Re-queues delivery of SMS rows that were saved locally but not yet sent.
 * Call enqueue(context) when the app dashboard is opened.
 */
public final class PendingSmsRecovery {

    private static final String WORK_NAME = "PendingReceivedSmsWork";

    private PendingSmsRecovery() {
        // Utility class.
    }

    public static void enqueue(Context context) {
        Context appContext = context.getApplicationContext();

        SharedPreferences consent = appContext.getSharedPreferences(
                "AppSetup", Context.MODE_PRIVATE
        );
        SharedPreferences smsPrefs = appContext.getSharedPreferences(
                "SmsPrefs", Context.MODE_PRIVATE
        );

        // Never forward unless the user has accepted and enabled forwarding.
        if (!consent.getBoolean("consent_done", false)) {
            return;
        }

        if (!smsPrefs.getBoolean("sms_forwarding_enabled", false)) {
            return;
        }

        if (appContext.checkSelfPermission(Manifest.permission.RECEIVE_SMS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        OneTimeWorkRequest request =
                new OneTimeWorkRequest.Builder(PendingSmsWorker.class)
                        .setConstraints(constraints)
                        .setBackoffCriteria(
                                BackoffPolicy.EXPONENTIAL,
                                30,
                                TimeUnit.SECONDS
                        )
                        .build();

        WorkManager.getInstance(appContext).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
        );
    }
}
