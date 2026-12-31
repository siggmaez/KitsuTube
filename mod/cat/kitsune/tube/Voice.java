/*
 * KitsuTube (GPL-3.0). Voice input: the microphone is turned into text by a tinyasr model that is
 * inside the apk. Nothing is sent anywhere, the sound is not kept, and what is said is not logged.
 */
package cat.kitsune.tube;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.PopupWindow;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

final class Voice {

    static final String[] LANGS = {"ru", "en", "uk", "kk"};
    static final String[] NAMES = {"Русский", "English", "Українська", "Қазақша"};
    private static final int ASK_MICROPHONE = 4711;
    private static final int LONGEST = 16000 * 120, QUIET = 16000 * 10;

    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static long models; // loaded on the recording thread, one at a time: each takes some 120 MB
    private static String modelsFile;
    private static Voice running;
    private static Boolean supported;

    static boolean on(Context c) { return Style.prefs(c).getBoolean("voice", true); }

    static int lang(Context c) {
        String own = c.getResources().getConfiguration().getLocales().get(0).getLanguage();
        int usual = own.equals("kk") ? 3 : own.equals("uk") ? 2 : own.equals("en") ? 1 : 0;
        int value = Style.prefs(c).getInt("voice_lang", usual);
        return value >= 0 && value < LANGS.length ? value : usual;
    }

    static boolean supported() {
        if (supported == null) {
            try {
                System.loadLibrary("kitsuasr");
                supported = true;
            } catch (Throwable missing) {
                supported = false;
            }
        }
        return supported;
    }

    // ----- the recording -------------------------------------------------------------------

    private final EditText field;
    private final ImageView button;
    private final Context app;
    private volatile boolean stop;
    private String shown = "";
    private int at = -1;

    private Voice(EditText field, ImageView button) {
        this.field = field;
        this.button = button;
        app = field.getContext().getApplicationContext();
    }

    static boolean listening(EditText field) {
        return running != null && running.field == field;
    }

    static void stop() {
        if (running != null) running.stop = true;
    }

    /** The microphone button was pressed. */
    static void toggle(Activity activity, EditText field, ImageView button) {
        if (running != null) {
            stop();
            return;
        }
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, ASK_MICROPHONE);
            say(activity, "Разрешите микрофон и нажмите ещё раз");
            return;
        }
        if (!supported()) {
            say(activity, "Голосовой ввод не поддерживается на этом телефоне");
            return;
        }
        Voice voice = new Voice(field, button);
        running = voice;
        voice.paint(true);
        String lang = LANGS[lang(activity)];
        new Thread(() -> voice.listen(lang), "kitsu-voice").start();
    }

    private static int index(String lang) {
        for (int i = 0; i < LANGS.length; i++) {
            if (LANGS[i].equals(lang)) return i;
        }
        return 0;
    }

    private static void say(Context c, String words) {
        Toast.makeText(c, words, Toast.LENGTH_SHORT).show();
    }

    private void paint(boolean listening) {
        int accent = Style.accent(button.getContext()) | 0xFF000000;
        button.setImageDrawable(new Glyph(listening ? "stop" : "mic", Style.onAccent(button.getContext())));
        android.graphics.drawable.GradientDrawable plate = new android.graphics.drawable.GradientDrawable();
        plate.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        plate.setColor(listening ? 0xFFE53935 : accent);
        button.setBackground(plate);
        button.setContentDescription(listening ? "Остановить запись" : "Голосовой ввод");
    }

    private void listen(String lang) {
        AudioRecord mic = null;
        long session = 0;
        String failed = null;
        try {
            // English, Russian and Ukrainian are one model, Kazakh another
            String file = lang.equals("kk") ? "asr-kk.tzf" : "asr.tzf";
            if (models == 0 || !file.equals(modelsFile)) {
                if (models != 0) Asr.free(models);
                models = 0;
                File model = unpack(file), vad = unpack("vad.onnx");
                models = Asr.load(model.getPath(), vad.getPath(), 2);
                modelsFile = file;
            }
            session = models == 0 ? 0 : Asr.start(models, lang);
            if (session == 0) {
                failed = "Не получилось загрузить модель речи";
                return;
            }
            int size = Math.max(16000, 4 * AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT));
            mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, size);
            mic.startRecording();
            if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                failed = "Микрофон занят";
                return;
            }
            Asr heard = new Asr();
            short[] part = new short[1600];
            int total = 0, silent = 0, peak = 0;
            ui.post(() -> say(app, "Говорите: " + NAMES[index(lang)]));
            while (!stop && total < LONGEST && silent < QUIET) {
                int n = mic.read(part, 0, part.length);
                if (n <= 0) break;
                total += n;
                silent += n;
                for (int i = 0; i < n; i++) peak = Math.max(peak, Math.abs(part[i]));
                if (heard.take(Asr.push(session, part, n))) {
                    silent = 0;
                    show(heard.text());
                }
            }
            mic.stop();
            if (heard.take(Asr.finish(session))) show(heard.text());
            // never the words: only how much was heard and how loud
            android.util.Log.i("KitsuTube", "voice: " + (total / 16000) + " s, " + lang + ", peak " + peak
                    + ", letters " + heard.text().length());
            if (heard.text().isEmpty()) {
                failed = peak < 500 ? "Микрофон молчит: проверьте, не занят ли он другим приложением"
                        : "Ничего не расслышал. Проверьте язык в настройках";
            }
        } catch (Throwable broke) {
            failed = "Голосовой ввод не сработал";
            android.util.Log.w("KitsuTube", "voice: " + broke.getClass().getSimpleName());
        } finally {
            if (mic != null) mic.release();
            if (session != 0) Asr.end(session);
            String told = failed;
            ui.post(() -> {
                running = null;
                paint(false);
                if (told != null) say(app, told);
            });
        }
    }

    /** The model is read by its path, so it is copied out of the apk once. */
    private File unpack(String name) throws IOException {
        File folder = new File(app.getNoBackupFilesDir(), "kitsu-asr");
        File file = new File(folder, Updates.VERSION + "-" + name);
        if (file.exists()) return file;
        folder.mkdirs();
        File part = new File(folder, name + ".part");
        try (InputStream in = app.getAssets().open("kitsutube/asr/" + name);
                OutputStream out = new FileOutputStream(part)) {
            byte[] block = new byte[1 << 16];
            for (int n; (n = in.read(block)) > 0; ) out.write(block, 0, n);
        }
        if (!part.renameTo(file)) throw new IOException("rename");
        File[] old = folder.listFiles();
        if (old != null) {
            for (File other : old) {
                if (other.getName().endsWith("-" + name) && !other.equals(file)) other.delete();
            }
        }
        return file;
    }

    /** Puts what has been heard where the cursor was, over what was there of it before. */
    private void show(String text) {
        ui.post(() -> {
            // the page was drawn anew or the window closed: the old field is nobody's now
            if (!field.isAttachedToWindow()) {
                stop = true;
                return;
            }
            Editable all = field.getText();
            if (at < 0) {
                at = field.getSelectionStart() < 0 ? all.length() : field.getSelectionStart();
                if (at > 0 && !Character.isWhitespace(all.charAt(at - 1))) {
                    all.insert(at, " ");
                    at++;
                }
            }
            int to = at + shown.length();
            // the person has changed the text meanwhile: their words are not to be written over
            if (to > all.length() || !all.subSequence(at, to).toString().equals(shown)) {
                stop = true;
                return;
            }
            int before = all.length();
            all.replace(at, to, text);
            shown = text.substring(0, Math.max(0, Math.min(text.length(), all.length() - before + shown.length())));
        });
    }

    // ----- the button over YouTube's own fields --------------------------------------------

    private static Activity watched;
    private static PopupWindow bubble;
    private static EditText under;
    private static final Runnable look = new Runnable() {
        @Override
        public void run() {
            Activity a = watched;
            if (a == null) return;
            EditText now = on(a) ? composing() : null;
            if (now != under) {
                hide();
                if (now != null) show(a, now);
            }
            ui.postDelayed(this, 400);
        }
    };

    static void attach(Activity activity) {
        if (Build.VERSION.SDK_INT < 29) return; // the comment window cannot be found before Android 10
        watched = activity;
        ui.removeCallbacks(look);
        ui.post(look);
    }

    static void detach(Activity activity) {
        stop(); // nothing is recorded once the screen is left, the mod's own screens included
        if (watched != activity) return;
        watched = null;
        ui.removeCallbacks(look);
        hide();
    }

    /** The field being written in, if it is one for longer text: comments and replies, not search. */
    private static EditText composing() {
        for (View root : WindowInspector.getGlobalWindowViews()) {
            View focus = root.findFocus();
            if (focus instanceof EditText && focus.isShown()
                    && (((EditText) focus).getInputType() & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0) {
                return (EditText) focus;
            }
        }
        return null;
    }

    private static void show(Activity activity, EditText field) {
        if (field.getWidth() == 0 || !field.isAttachedToWindow()) return;
        float dp = field.getResources().getDisplayMetrics().density;
        int size = (int) (48 * dp);
        ImageView button = new ImageView(field.getContext());
        int pad = (int) (12 * dp);
        button.setPadding(pad, pad, pad, pad);
        Voice voice = new Voice(field, button);
        voice.paint(false);
        button.setOnClickListener(v -> toggle(activity, field, button));
        // a long press goes to the next language
        button.setOnLongClickListener(v -> {
            if (running != null) return true;
            int next = (lang(activity) + 1) % LANGS.length;
            Style.prefs(activity).edit().putInt("voice_lang", next).apply();
            say(activity, "Голосовой ввод: " + NAMES[next]);
            return true;
        });
        PopupWindow popup = new PopupWindow(button, size, size, false);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED);
        popup.setClippingEnabled(false);
        popup.setElevation(6 * dp);
        try {
            popup.showAsDropDown(field, field.getWidth() - size, -(field.getHeight() + size + (int) (14 * dp)),
                    Gravity.TOP | Gravity.LEFT);
            bubble = popup;
            under = field;
        } catch (RuntimeException gone) { // the window closed between the look and now
            android.util.Log.w("KitsuTube", "voice: the button could not be shown");
        }
    }

    private static void hide() {
        if (under != null && listening(under)) stop();
        if (bubble != null) {
            try {
                bubble.dismiss();
            } catch (RuntimeException alreadyGone) {
                // its window is gone with the field's
            }
        }
        bubble = null;
        under = null;
    }
}
