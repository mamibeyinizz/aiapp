package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.utils.SoundSettingsManager

/** Çağrı bildirimi kaydırılıp kapatılınca (deleteIntent) çalan çağrı sesini durdurur. */
class CallSoundStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        SoundSettingsManager.stopCallSound()
    }
}
