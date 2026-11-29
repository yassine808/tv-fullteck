import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;

public class Codecs {
    public static void main(String[] args) {
        String[] want = {"video/x-vnd.on2.vp9", "video/hevc", "video/av01", "video/avc"};
        MediaCodecInfo[] infos = new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos();
        for (MediaCodecInfo ci : infos) {
            if (ci.isEncoder()) continue;
            for (String type : ci.getSupportedTypes()) {
                boolean interesting = false;
                for (String w : want) if (w.equals(type)) interesting = true;
                if (!interesting) continue;
                if (!ci.isHardwareAccelerated()) continue;
                MediaCodecInfo.CodecCapabilities caps = ci.getCapabilitiesForType(type);
                StringBuilder sb = new StringBuilder();
                for (MediaCodecInfo.CodecProfileLevel pl : caps.profileLevels) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(pl.profile);
                }
                System.out.println(ci.getName() + "  [" + type + "]");
                System.out.println("      raw profiles: " + sb);
                System.out.println("      HDR10 (ST2084/BT2020): " + hdr(caps, type, MediaFormat.COLOR_TRANSFER_ST2084));
                System.out.println("      HLG   (HLG/BT2020):    " + hdr(caps, type, MediaFormat.COLOR_TRANSFER_HLG));
                System.out.println("      SDR   (SDR/BT709):     " + hdr(caps, type, MediaFormat.COLOR_TRANSFER_SDR_VIDEO));
            }
        }
    }

    static String hdr(MediaCodecInfo.CodecCapabilities caps, String type, int transfer) {
        try {
            MediaFormat f = MediaFormat.createVideoFormat(type, 1920, 1080);
            f.setInteger(MediaFormat.KEY_COLOR_TRANSFER, transfer);
            if (transfer != MediaFormat.COLOR_TRANSFER_SDR_VIDEO) {
                f.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT2020);
            }
            return caps.isFormatSupported(f) ? "yes" : "no";
        } catch (Throwable t) {
            return "err:" + t.getClass().getSimpleName();
        }
    }
}
