package com.example.safesmstest;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.provider.Telephony;
import android.telephony.SmsMessage;

import androidx.work.*;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SmsReceiver extends BroadcastReceiver {

    private static final ExecutorService EXECUTOR =
            Executors.newSingleThreadExecutor();

    @Override
    public void onReceive(Context context, Intent intent) {

        if (intent == null ||
                !Telephony.Sms.Intents.SMS_RECEIVED_ACTION
                        .equals(intent.getAction())) {
            return;
        }

        // Consent မရှိလျှင် SMS ကို မသိမ်း၊ မပို့ပါ။
        SharedPreferences setup =
                context.getSharedPreferences(
                        "AppSetup", Context.MODE_PRIVATE);

        if (!setup.getBoolean("consent_done", false)) {
            return;
        }

        // Android SMS permission ကို စစ်မယ်။
        if (context.checkSelfPermission(
                Manifest.permission.RECEIVE_SMS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        SharedPreferences prefs =
                context.getSharedPreferences(
                        "SmsPrefs", Context.MODE_PRIVATE);

        if (!prefs.getBoolean("sms_forwarding_enabled", false)) {
            return;
        }

        SmsMessage[] parts =
                Telephony.Sms.Intents.getMessagesFromIntent(intent);

        if (parts == null || parts.length == 0) {
            return;
        }

        String sender =
                parts[0].getDisplayOriginatingAddress();

        StringBuilder body = new StringBuilder();
        long time = parts[0].getTimestampMillis();

        for (SmsMessage part : parts) {
            if (part != null) {
                body.append(part.getMessageBody());
            }
        }

        String from = sender == null ? "Unknown" : sender;
        String message = body.toString();

        PendingResult pending = goAsync();

        EXECUTOR.execute(() -> {
            try {
                // နောက်ဆုံးရ SMS အချက်အလက် သိမ်းမယ်။
                prefs.edit()
                        .putString("last_sms_sender", from)
                        .putString("last_sms_body", message)
                        .putLong("last_sms_time", time)
                        .apply();

                // SMS ကို Local Database ထဲ သိမ်းမယ်။
                SmsDatabase.getDatabase(context)
                        .smsDao()
                        .insertSms(
                                new SmsEntity(from, message, time));

                // Internet ရှိမှ Worker အလုပ်လုပ်မယ်။
                Constraints constraints =
                        new Constraints.Builder()
                                .setRequiredNetworkType(
                                        NetworkType.CONNECTED)
                                .build();

                OneTimeWorkRequest request =
                        new OneTimeWorkRequest.Builder(
                                PendingSmsWorker.class)
                                .setConstraints(constraints)
                                .build();

                WorkManager.getInstance(context).enqueueUniqueWork(
                        "PendingReceivedSmsWork",
                        ExistingWorkPolicy.APPEND_OR_REPLACE,
                        request
                );

            } catch (Exception e) {
                android.util.Log.e(
                        "SmsReceiver",
                        "Unable to queue SMS",
                        e
                );
            } finally {
                pending.finish();
            }
        });
    }
}
