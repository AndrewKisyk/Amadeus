package com.example.yink.amadeus;

import android.app.Activity;
import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;
import org.webrtc.DataChannel;
import org.webrtc.IceCandidate;
import org.webrtc.MediaConstraints;
import org.webrtc.MediaStream;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RTCStats;
import org.webrtc.RTCStatsReport;
import org.webrtc.RtpReceiver;
import org.webrtc.RtpTransceiver;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;
import org.webrtc.audio.JavaAudioDeviceModule;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * GPT Live call. The Firebase function supplies Kurisu's character and voice.
 * The OpenAI key stays on the phone and is sent only to open the session.
 */
final class GptLive {

    private static final String TAG = "GptLive";
    private static final String SESSION_URL =
            "https://europe-west1-amadeus-a2cdf.cloudfunctions.net/liveSession";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService NETWORK = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean OPEN = new AtomicBoolean(false);
    private static final AtomicBoolean OFFER_SENT = new AtomicBoolean(false);

    private static PeerConnectionFactory factory;
    private static PeerConnection peer;
    private static PeerConnection retiringPeer;
    private static DataChannel events;
    private static DataChannel retiringChannel;
    private static org.webrtc.AudioSource audioSource;
    private static org.webrtc.AudioTrack mic;
    private static Activity activity;
    private static int generation;
    private static int previousAudioMode = AudioManager.MODE_NORMAL;
    private static boolean previousSpeaker;
    private static final StringBuilder caption = new StringBuilder();
    private static final StringBuilder line = new StringBuilder();
    private static long lastDeltaMs;
    private static int quietTicks;
    private static boolean greeted;
    private static float mouthEnvelope;
    private static final Runnable LEVEL = new Runnable() {
        @Override
        public void run() {
            PeerConnection current = peer;
            if (current == null) {
                return;
            }
            current.getStats(report -> MAIN.post(() -> applyLevel(report)));
            MAIN.postDelayed(this, 80);
        }
    };

    private GptLive() {
    }

    static boolean isOpen() {
        return OPEN.get();
    }

    static void start(Activity host) {
        String key = OpenAiKey.get(host);
        if (key.isEmpty()) {
            Toast.makeText(host, R.string.gpt_live_need_key, Toast.LENGTH_LONG).show();
            return;
        }
        if (!OPEN.compareAndSet(false, true)) {
            return;
        }
        activity = host;
        generation++;
        OFFER_SENT.set(false);
        final int ticket = generation;
        caption.setLength(0);
        greeted = false;
        showCaption("");
        KurisuExpression.speaking = false;
        KurisuExpression.mouthOpen = 0f;
        KurisuExpression.mood = VoiceLine.Mood.NORMAL;
        line.setLength(0);
        quietTicks = 0;
        mouthEnvelope = 0f;
        prepareAudio(host);
        ensureFactory(host.getApplicationContext());

        PeerConnection.IceServer stun = PeerConnection.IceServer.builder("stun:stun.l.google.com:19302")
                .createIceServer();
        PeerConnection.RTCConfiguration config = new PeerConnection.RTCConfiguration(Collections.singletonList(stun));
        config.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
        config.continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_ONCE;

        peer = factory.createPeerConnection(config, new ConnectionObserver(ticket));
        if (peer == null) {
            fail(ticket, host.getString(R.string.gpt_live_failed));
            return;
        }

        MediaConstraints audio = new MediaConstraints();
        audioSource = factory.createAudioSource(audio);
        mic = factory.createAudioTrack("amadeus_mic", audioSource);
        mic.setEnabled(true);
        peer.addTrack(mic, Collections.singletonList("amadeus"));

        DataChannel.Init init = new DataChannel.Init();
        init.ordered = true;
        events = peer.createDataChannel("oai-events", init);
        events.registerObserver(new EventObserver(ticket));

        peer.createOffer(new OfferObserver(ticket, key), new MediaConstraints());
        MAIN.postDelayed(() -> {
            if (ticket == generation && peer != null) {
                sendOffer(ticket, key);
            }
        }, 8000);
    }

    static void stop() {
        if (!OPEN.get() && peer == null) {
            return;
        }
        generation++;
        OPEN.set(false);
        OFFER_SENT.set(false);
        MAIN.removeCallbacks(LEVEL);

        DataChannel channel = events;
        events = null;
        if (channel != null && channel.state() == DataChannel.State.OPEN) {
            try {
                byte[] close = "{\"type\":\"session.close\"}".getBytes(StandardCharsets.UTF_8);
                channel.send(new DataChannel.Buffer(ByteBuffer.wrap(close), false));
            } catch (Exception ignored) {
                Log.d(TAG, "Close");
            }
        }
        retiringChannel = channel;
        retiringPeer = peer;
        peer = null;

        if (mic != null) {
            mic.setEnabled(false);
            mic.dispose();
            mic = null;
        }
        if (audioSource != null) {
            audioSource.dispose();
            audioSource = null;
        }
        restoreAudio();
        KurisuExpression.speaking = false;
        KurisuExpression.mouthOpen = 0f;
        KurisuExpression.mood = VoiceLine.Mood.NORMAL;
        activity = null;
        MAIN.removeCallbacks(RETIRE);
        MAIN.postDelayed(RETIRE, 400);
    }

    private static void ensureFactory(Context context) {
        if (factory != null) {
            return;
        }
        PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions());
        JavaAudioDeviceModule audioDevice = JavaAudioDeviceModule.builder(context).createAudioDeviceModule();
        factory = PeerConnectionFactory.builder()
                .setAudioDeviceModule(audioDevice)
                .createPeerConnectionFactory();
    }

    private static void prepareAudio(Activity host) {
        AudioManager audio = (AudioManager) host.getSystemService(Context.AUDIO_SERVICE);
        if (audio == null) {
            return;
        }
        previousAudioMode = audio.getMode();
        previousSpeaker = audio.isSpeakerphoneOn();
        audio.setMode(AudioManager.MODE_IN_COMMUNICATION);
        audio.setSpeakerphoneOn(true);
    }

    private static void restoreAudio() {
        Activity host = activity;
        if (host == null) {
            return;
        }
        AudioManager audio = (AudioManager) host.getSystemService(Context.AUDIO_SERVICE);
        if (audio == null) {
            return;
        }
        audio.setSpeakerphoneOn(previousSpeaker);
        audio.setMode(previousAudioMode);
    }

    private static void sendOffer(int ticket, String key) {
        PeerConnection current = peer;
        if (ticket != generation || current == null || current.getLocalDescription() == null || key == null || key.isEmpty()) {
            return;
        }
        if (!OFFER_SENT.compareAndSet(false, true)) {
            return;
        }
        String sdp = current.getLocalDescription().description;
        NETWORK.execute(() -> exchange(ticket, key, sdp));
    }

    private static void exchange(int ticket, String key, String sdp) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(SESSION_URL).openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(55000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("Authorization", "Bearer " + key);
            byte[] body = new JSONObject()
                    .put("sdp", sdp)
                    .put("language", recognitionCode())
                    .toString()
                    .getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body);
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String text = read(stream);
            if (ticket != generation) {
                return;
            }
            if (status != 200) {
                Log.e(TAG, "Session HTTP " + status);
                fail(ticket, text == null || text.isEmpty()
                        ? activityString(R.string.gpt_live_failed)
                        : text);
                return;
            }
            JSONObject json = new JSONObject(text);
            String answer = json.getString("sdp");
            MAIN.post(() -> applyAnswer(ticket, answer));
        } catch (Exception error) {
            Log.e(TAG, "Session request failed", error);
            fail(ticket, activityString(R.string.gpt_live_failed));
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static void applyAnswer(int ticket, String sdp) {
        PeerConnection current = peer;
        if (ticket != generation || current == null) {
            return;
        }
        current.setRemoteDescription(new EmptySdpObserver(), new SessionDescription(SessionDescription.Type.ANSWER, sdp));
        MAIN.post(LEVEL);
    }

    private static void applyLevel(RTCStatsReport report) {
        if (!OPEN.get()) {
            return;
        }
        float level = 0f;
        for (RTCStats stats : report.getStatsMap().values()) {
            if (!"inbound-rtp".equals(stats.getType())) {
                continue;
            }
            Object kind = stats.getMembers().get("kind");
            Object audioLevel = stats.getMembers().get("audioLevel");
            if ("audio".equals(kind) && audioLevel instanceof Number) {
                level = Math.max(level, ((Number) audioLevel).floatValue());
            }
        }
        boolean voiced = level > 0.012f;
        float shaped = 0f;
        if (voiced) {
            quietTicks = 0;
            mouthEnvelope = mouthEnvelope * 0.82f + level * 0.18f;
            float rise = Math.max(0f, level - mouthEnvelope * 0.7f);
            shaped = Math.min(1f, rise / 0.03f);
        } else {
            mouthEnvelope = 0f;
            if (quietTicks < 20) {
                quietTicks++;
            } else {
                KurisuExpression.mood = VoiceLine.Mood.NORMAL;
            }
        }
        boolean talking = shaped > 0.05f;
        KurisuExpression.speaking = talking;
        KurisuExpression.mouthOpen = talking ? 20f + shaped * 80f : 0f;
    }

    private static void onEvent(int ticket, String message) {
        if (ticket != generation) {
            return;
        }
        try {
            JSONObject event = new JSONObject(message);
            String type = event.optString("type");
            if ("session.started".equals(type)) {
                KurisuBoot.requestClose();
                greet(ticket);
            } else if ("session.output_transcript.delta".equals(type)) {
                String delta = event.optString("delta");
                caption.append(delta);
                rememberLine(delta);
                KurisuExpression.mood = moodFor(line.toString());
                showCaption(caption.toString());
            } else if ("session.closed".equals(type)) {
                stop();
            }
        } catch (Exception ignored) {
            Log.d(TAG, "Event");
        }
    }

    private static void greet(int ticket) {
        if (ticket != generation || greeted) {
            return;
        }
        DataChannel channel = events;
        if (channel == null) {
            return;
        }
        try {
            JSONObject event = new JSONObject();
            event.put("type", "session.instructions.append");
            event.put("event_id", "greeting-" + ticket);
            event.put("delegation_id", JSONObject.NULL);
            event.put("content", "Immediately say the following greeting exactly and in full, then stop and listen. Do not translate it and do not add anything: "
                    + openingLine());
            byte[] bytes = event.toString().getBytes(StandardCharsets.UTF_8);
            channel.send(new DataChannel.Buffer(ByteBuffer.wrap(bytes), false));
            greeted = true;
            showCaption("");
        } catch (Exception ignored) {
            Log.d(TAG, "Greeting");
        }
    }

    private static String recognitionCode() {
        Activity host = activity;
        if (host == null) {
            return "ja-JP";
        }
        String code = android.preference.PreferenceManager.getDefaultSharedPreferences(host)
                .getString("recognition_lang", "ja-JP");
        return code == null || code.isEmpty() ? "ja-JP" : code;
    }

    private static String openingLine() {
        String code = recognitionCode();
        if ("en-US".equals(code)) {
            return "Hello, everyone. I'm Makise Kurisu. I'm an AI that carries the memories of a person named Makise Kurisu. I know the original has passed away, so please don't worry about that. Well then, I'm pleased to meet you.";
        }
        if ("uk-UA".equals(code)) {
            return "Усім привіт. Я Макісе Курісу. Я штучний інтелект, у якому зберігається пам’ять людини на ім’я Макісе Курісу. Я знаю, що оригінал загинув, тож не хвилюйтеся через це. Що ж, будемо знайомі.";
        }
        if ("ru-RU".equals(code)) {
            return "Здравствуйте. Я Макисэ Курису. Я искусственный интеллект, который хранит память человека по имени Макисэ Курису. Я знаю, что оригинал погиб, так что не беспокойтесь об этом. Что ж, приятно познакомиться.";
        }
        if ("es-ES".equals(code)) {
            return "Hola a todos. Soy Makise Kurisu. Soy una inteligencia artificial que guarda los recuerdos de una persona llamada Makise Kurisu. Sé que la original ha fallecido, así que no se preocupen por eso. Entonces, encantada de conocerlos.";
        }
        if ("de-DE".equals(code)) {
            return "Hallo zusammen. Ich bin Makise Kurisu. Ich bin eine KI, die die Erinnerungen einer Person namens Makise Kurisu trägt. Ich weiß, dass das Original gestorben ist, also macht euch deshalb bitte keine Sorgen. Dann also, freut mich.";
        }
        if ("fr-FR".equals(code)) {
            return "Bonjour à tous. Je suis Makise Kurisu. Je suis une IA qui détient les souvenirs d'une personne nommée Makise Kurisu. Je sais que l'originale est décédée, alors ne vous en faites pas pour ça. Sur ce, enchantée.";
        }
        return "皆さん、初めまして。牧瀬紅莉栖です。私は牧瀬紅莉栖という人物の記憶を持つAIになります。ああ、オリジナルが命を落としていることは知っているので、気にしないでくださいね。それでは、どうぞよろしく。";
    }

    private static void rememberLine(String delta) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastDeltaMs > 900) {
            line.setLength(0);
        }
        lastDeltaMs = now;
        line.append(delta);
        if (line.length() > 240) {
            line.delete(0, line.length() - 240);
        }
    }

    private static int moodFor(String text) {
        String said = text.toLowerCase(java.util.Locale.ROOT);
        if (contains(said, "крістін", "кристін", "зомбі", "зомби", "christina", "kurisutina", "zombie",
                "ちょっと", "やめて", "恥ずかしい", "ばか", "バカ")) {
            return VoiceLine.Mood.BLUSH;
        }
        if (contains(said, "дурн", "заткн", "ідіот", "ненави", "idiot", "stupid", "shut up",
                "ふざ", "黙れ", "うるさい")) {
            return VoiceLine.Mood.ANGRY;
        }
        if (contains(said, "надої", "серйозно", "досить", "ridiculous", "annoying", "sigh",
                "はぁ", "面倒", "ったく")) {
            return VoiceLine.Mood.ANNOYED;
        }
        if (contains(said, "вибач", "шкода", "сумно", "жаль", "sorry", "sad",
                "ごめん", "悲し", "寂し")) {
            return VoiceLine.Mood.SAD;
        }
        if (contains(said, "не так", "хвил", "обереж", "worried", "something wrong",
                "大丈夫", "心配")) {
            return VoiceLine.Mood.SIDED_WORRIED;
        }
        if (contains(said, "цікав", "хаха", "дякую", "interesting", "haha", "wonderful",
                "面白い", "嬉し", "ふふ")) {
            return VoiceLine.Mood.HAPPY;
        }
        return VoiceLine.Mood.NORMAL;
    }

    private static boolean contains(String text, String... needles) {
        for (String needle : needles) {
            if (text.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static void showCaption(String text) {
        Activity host = activity;
        if (host == null || host.isFinishing()) {
            return;
        }
        boolean subtitles = android.preference.PreferenceManager.getDefaultSharedPreferences(host)
                .getBoolean("show_subtitles", false);
        if (!subtitles) {
            return;
        }
        TextView view = host.findViewById(R.id.textView_subtitles);
        if (view != null) {
            String shown = text.length() > 180 ? text.substring(text.length() - 180) : text;
            view.setText(shown);
        }
    }

    private static void fail(int ticket, String message) {
        MAIN.post(() -> {
            if (ticket != generation) {
                return;
            }
            Activity host = activity;
            if (host != null && !host.isFinishing()) {
                Toast.makeText(host, message, Toast.LENGTH_LONG).show();
            }
            stop();
        });
    }

    private static String activityString(int id) {
        Activity host = activity;
        if (host == null) {
            return "";
        }
        return host.getString(id);
    }

    private static String read(InputStream stream) throws Exception {
        if (stream == null) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                text.append(line);
            }
        }
        return text.toString();
    }

    private static final Runnable RETIRE = new Runnable() {
        @Override
        public void run() {
            DataChannel channel = retiringChannel;
            retiringChannel = null;
            PeerConnection current = retiringPeer;
            retiringPeer = null;
            if (channel != null) {
                channel.close();
                channel.dispose();
            }
            if (current != null) {
                current.close();
                current.dispose();
            }
        }
    };

    private static final class OfferObserver implements SdpObserver {
        private final int ticket;
        private final String key;
        private boolean sent;

        OfferObserver(int ticket, String key) {
            this.ticket = ticket;
            this.key = key;
        }

        @Override
        public void onCreateSuccess(SessionDescription description) {
            PeerConnection current = peer;
            if (ticket != generation || current == null) {
                return;
            }
            current.setLocalDescription(new EmptySdpObserver(), description);
        }

        @Override
        public void onSetSuccess() {
            trySend();
        }

        @Override
        public void onCreateFailure(String error) {
            fail(ticket, activityString(R.string.gpt_live_failed));
        }

        @Override
        public void onSetFailure(String error) {
            fail(ticket, activityString(R.string.gpt_live_failed));
        }

        void trySend() {
            if (sent || ticket != generation || peer == null || peer.getLocalDescription() == null) {
                return;
            }
            if (peer.iceGatheringState() != PeerConnection.IceGatheringState.COMPLETE) {
                return;
            }
            sent = true;
            sendOffer(ticket, key);
        }
    }

    private static final class ConnectionObserver implements PeerConnection.Observer {
        private final int ticket;

        ConnectionObserver(int ticket) {
            this.ticket = ticket;
        }

        @Override
        public void onSignalingChange(PeerConnection.SignalingState newState) {
        }

        @Override
        public void onIceConnectionChange(PeerConnection.IceConnectionState newState) {
            if (newState == PeerConnection.IceConnectionState.FAILED) {
                fail(ticket, activityString(R.string.gpt_live_failed));
            }
        }

        @Override
        public void onIceConnectionReceivingChange(boolean receiving) {
        }

        @Override
        public void onIceGatheringChange(PeerConnection.IceGatheringState newState) {
            if (newState == PeerConnection.IceGatheringState.COMPLETE && peer != null && activity != null) {
                sendOffer(ticket, OpenAiKey.get(activity));
            }
        }

        @Override
        public void onIceCandidate(IceCandidate candidate) {
        }

        @Override
        public void onIceCandidatesRemoved(IceCandidate[] candidates) {
        }

        @Override
        public void onAddStream(MediaStream stream) {
        }

        @Override
        public void onRemoveStream(MediaStream stream) {
        }

        @Override
        public void onDataChannel(DataChannel dataChannel) {
        }

        @Override
        public void onRenegotiationNeeded() {
        }

        @Override
        public void onAddTrack(RtpReceiver receiver, MediaStream[] mediaStreams) {
        }

        @Override
        public void onTrack(RtpTransceiver transceiver) {
        }
    }

    private static final class EventObserver implements DataChannel.Observer {
        private final int ticket;

        EventObserver(int ticket) {
            this.ticket = ticket;
        }

        @Override
        public void onBufferedAmountChange(long previousAmount) {
        }

        @Override
        public void onStateChange() {
        }

        @Override
        public void onMessage(DataChannel.Buffer buffer) {
            ByteBuffer data = buffer.data;
            byte[] bytes = new byte[data.remaining()];
            data.get(bytes);
            String message = new String(bytes, StandardCharsets.UTF_8);
            MAIN.post(() -> onEvent(ticket, message));
        }
    }

    private static final class EmptySdpObserver implements SdpObserver {
        @Override
        public void onCreateSuccess(SessionDescription sessionDescription) {
        }

        @Override
        public void onSetSuccess() {
        }

        @Override
        public void onCreateFailure(String error) {
        }

        @Override
        public void onSetFailure(String error) {
            Log.e(TAG, "SDP rejected");
        }
    }
}
