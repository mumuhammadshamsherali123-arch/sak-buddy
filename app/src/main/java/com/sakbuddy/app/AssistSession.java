package com.sakbuddy.app;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.service.voice.VoiceInteractionSession;

public class AssistSession extends VoiceInteractionSession {
    public AssistSession(Context c) { super(c); }

    @Override
    public void onShow(Bundle args, int showFlags) {
        super.onShow(args, showFlags);
        try {
            Intent i = new Intent(getContext(), BuddyService.class).setAction("SHOW").putExtra("assist", true);
            if (Build.VERSION.SDK_INT >= 26) getContext().startForegroundService(i); else getContext().startService(i);
        } catch (Exception e) { }
        hide();
        finish();
    }
}
