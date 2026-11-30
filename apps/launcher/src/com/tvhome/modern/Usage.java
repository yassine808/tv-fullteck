package com.tvhome.modern;

import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.ComponentName;
import android.content.Context;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the family did and is doing: when each app was last used (for "last used first") and
 * what is playing right now. Both degrade quietly: without the usage-stats app-op the order
 * falls back to favourites, and without the notification listener "now playing" falls back to
 * "audio is playing" with no title.
 *
 * Grants (once, from adb):
 *   appops set com.tvhome.modern GET_USAGE_STATS allow
 *   cmd notification allow_listener com.tvhome.modern/com.tvhome.modern.MediaListener
 */
final class Usage {

    private Usage() {
    }

    /** package -> last time used (ms), over the last 30 days; empty when not permitted. */
    static Map<String, Long> lastUsed(Context c) {
        Map<String, Long> out = new HashMap<>();
        try {
            UsageStatsManager um = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis();
            List<UsageStats> list = um.queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - 30L * 86_400_000L, now);
            if (list != null) {
                for (UsageStats u : list) {
                    if (u.getLastTimeUsed() <= 0) {
                        continue;
                    }
                    Long prev = out.get(u.getPackageName());
                    if (prev == null || u.getLastTimeUsed() > prev) {
                        out.put(u.getPackageName(), u.getLastTimeUsed());
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** What is playing, or null. */
    static final class Playing {
        String pkg, title, artist;
    }

    static Playing nowPlaying(Context c) {
        try {
            MediaSessionManager msm = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> cs = msm.getActiveSessions(new ComponentName(c, MediaListener.class));
            for (MediaController mc : cs) {
                PlaybackState st = mc.getPlaybackState();
                if (st == null || st.getState() != PlaybackState.STATE_PLAYING) {
                    continue;
                }
                Playing p = new Playing();
                p.pkg = mc.getPackageName();
                MediaMetadata md = mc.getMetadata();
                if (md != null) {
                    p.title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
                    p.artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
                }
                return p;
            }
        } catch (SecurityException e) {
            // listener not enabled: fall through to the audio check
        } catch (Exception ignored) {
        }
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am != null && am.isMusicActive()) {
            return new Playing();   // something plays; we cannot say what
        }
        return null;
    }
}
