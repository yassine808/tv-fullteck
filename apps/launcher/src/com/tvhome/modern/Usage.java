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

    /** What is playing (or paused, but still resumable), or null. */
    static final class Playing {
        String pkg, title, artist;
        android.graphics.Bitmap art;
        MediaController controller;   // null when only "audio is active" is known
        boolean playing;
        long duration;                // ms, 0 when unknown
        long position, positionAt;    // position at uptime positionAt
        float speed;

        /** Current position, extrapolated while playing. */
        long now() {
            if (!playing) {
                return position;
            }
            long p = position + (long) ((android.os.SystemClock.elapsedRealtime() - positionAt) * (speed == 0 ? 1 : speed));
            return duration > 0 ? Math.min(p, duration) : p;
        }

        String key() {
            return pkg + "|" + title + "|" + artist + "|" + playing;
        }
    }

    static Playing nowPlaying(Context c) {
        try {
            MediaSessionManager msm = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> cs = msm.getActiveSessions(new ComponentName(c, MediaListener.class));
            MediaController pick = null;
            for (MediaController mc : cs) {   // the system lists the most recent session first
                PlaybackState st = mc.getPlaybackState();
                if (st != null && st.getState() == PlaybackState.STATE_PLAYING) {
                    pick = mc;
                    break;
                }
            }
            if (pick == null) {
                for (MediaController mc : cs) {
                    PlaybackState st = mc.getPlaybackState();
                    MediaMetadata md = mc.getMetadata();
                    if (st != null && (st.getState() == PlaybackState.STATE_PAUSED || st.getState() == PlaybackState.STATE_BUFFERING)
                            && md != null && md.getString(MediaMetadata.METADATA_KEY_TITLE) != null) {
                        pick = mc;
                        break;
                    }
                }
            }
            if (pick != null) {
                return from(pick);
            }
        } catch (SecurityException e) {
            // listener not enabled: fall through to the audio check
        } catch (Exception ignored) {
        }
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am != null && am.isMusicActive()) {
            Playing p = new Playing();   // something plays; we cannot say what
            p.playing = true;
            return p;
        }
        return null;
    }

    static Playing from(MediaController mc) {
        Playing p = new Playing();
        p.controller = mc;
        p.pkg = mc.getPackageName();
        PlaybackState st = mc.getPlaybackState();
        if (st != null) {
            p.playing = st.getState() == PlaybackState.STATE_PLAYING;
            p.position = Math.max(0, st.getPosition());
            p.positionAt = st.getLastPositionUpdateTime();
            p.speed = st.getPlaybackSpeed();
        }
        MediaMetadata md = mc.getMetadata();
        if (md != null) {
            p.title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
            if (p.title == null) {
                p.title = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
            }
            p.artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
            if (p.artist == null) {
                p.artist = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
            }
            if (p.artist == null) {
                p.artist = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
            }
            p.duration = Math.max(0, md.getLong(MediaMetadata.METADATA_KEY_DURATION));
            p.art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (p.art == null) {
                p.art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
            }
            if (p.art == null) {
                p.art = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            }
        }
        return p;
    }
}
