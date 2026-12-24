package app.benedict.voice;

import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.os.Build;

/** Scope hands-free routing to one user-started listening session. */
final class MicRoute implements AutoCloseable {
    static final int AUTO=0, PHONE=1, BLUETOOTH=2, WIRED=3;
    static final String[] CHOICES={"Automatic", "Phone microphone", "Bluetooth hands-free", "Wired or USB microphone"};

    private final AudioManager audio;
    final int choice;
    private boolean modeChanged, scoStarted, deviceRequested;

    MicRoute(AudioManager audio, int choice) {
        this.audio=audio;
        this.choice=choice;
    }

    static boolean accepts(int choice, int type) {
        switch (choice) {
            case AUTO: return true;
            case PHONE: return type==AudioDeviceInfo.TYPE_BUILTIN_MIC;
            case BLUETOOTH: return type==AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    type==AudioDeviceInfo.TYPE_BLE_HEADSET;
            case WIRED: return type==AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    type==AudioDeviceInfo.TYPE_USB_HEADSET || type==AudioDeviceInfo.TYPE_USB_DEVICE ||
                    type==AudioDeviceInfo.TYPE_USB_ACCESSORY;
            default: return false;
        }
    }

    static String label(int type) {
        if (accepts(BLUETOOTH,type)) return "Bluetooth hands-free mic";
        if (accepts(PHONE,type)) return "Phone microphone";
        if (accepts(WIRED,type)) return "Wired or USB mic";
        return type==AudioDeviceInfo.TYPE_UNKNOWN ? "Input not reported by Android" : "Other Android microphone";
    }

    static AudioAttributes output(boolean bluetooth) {
        return new AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .setUsage(bluetooth ? AudioAttributes.USAGE_VOICE_COMMUNICATION : AudioAttributes.USAGE_MEDIA).build();
    }

    @SuppressWarnings("deprecation")
    boolean select(AudioRecord mic) {
        if (choice==AUTO) return true;
        if (choice==BLUETOOTH) {
            if (audio.getMode()!=AudioManager.MODE_NORMAL) return false;
            if (Build.VERSION.SDK_INT>=31) {
                for (AudioDeviceInfo speaker : audio.getAvailableCommunicationDevices()) {
                    if (!accepts(BLUETOOTH,speaker.getType())) continue;
                    audio.setMode(AudioManager.MODE_IN_COMMUNICATION);
                    modeChanged=true;
                    deviceRequested=audio.setCommunicationDevice(speaker);
                    return deviceRequested;
                }
                return false;
            }
            if (!audio.isBluetoothScoAvailableOffCall()) return false;
            audio.setMode(AudioManager.MODE_IN_COMMUNICATION);
            modeChanged=true;
            audio.startBluetoothSco();
            scoStarted=true;
            audio.setBluetoothScoOn(true);
            return true;
        }
        for (AudioDeviceInfo source : audio.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
            if (accepts(choice,source.getType()) && mic.setPreferredDevice(source)) return true;
        }
        return false;
    }

    String unavailable() {
        return choice==BLUETOOTH ?
            "The Bluetooth microphone isn’t active. Check that Calls is enabled for the speaker, or select Phone microphone and use the speaker for replies." :
            "The selected microphone is unavailable. Reconnect it or choose Automatic in Settings.";
    }

    @SuppressWarnings("deprecation")
    @Override public void close() {
        try {
            if (Build.VERSION.SDK_INT>=31 && deviceRequested) audio.clearCommunicationDevice();
            if (scoStarted) {
                audio.setBluetoothScoOn(false);
                audio.stopBluetoothSco();
            }
        } catch (RuntimeException ignored) {
            // Bluetooth may already have disconnected or its permission may have been withdrawn.
        } finally {
            if (modeChanged) {
                try { audio.setMode(AudioManager.MODE_NORMAL); } catch (RuntimeException ignored) {}
            }
        }
    }
}
