package com.example.safetycall;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.util.Base64;
import android.util.Log;

import androidx.core.app.ActivityCompat;

import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

public class ElevenLabsManager {
    private static final String TAG = "ElevenLabsManager";
    private static final String AGENT_ID = "agent_4301ky3zbjndfycs8bz2aq0wwy3f";
    private static final String WS_URL = "wss://api.elevenlabs.io/v1/convai/conversation?agent_id=" + AGENT_ID;

    private static final int SAMPLE_RATE = 16000;
    private static final int CHANNEL_CONFIG_IN = AudioFormat.CHANNEL_IN_MONO;
    private static final int CHANNEL_CONFIG_OUT = AudioFormat.CHANNEL_OUT_MONO;
    private static final int AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT;

    private Context context;
    private OkHttpClient client;
    private WebSocket webSocket;

    private AudioRecord audioRecord;
    private AudioTrack audioTrack;
    
    private Thread recordingThread;
    private AtomicBoolean isRecording = new AtomicBoolean(false);

    private OnAgentStateChangeListener stateListener;

    public interface OnAgentStateChangeListener {
        void onAgentSpeaking(boolean isSpeaking);
    }

    public ElevenLabsManager(Context context, OnAgentStateChangeListener listener) {
        this.context = context;
        this.stateListener = listener;
        client = new OkHttpClient.Builder().build();
    }

    public void start() {
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Log.e(TAG, "Record audio permission not granted");
            return;
        }

        int minBufferSizeIn = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG_IN, AUDIO_FORMAT);
        audioRecord = new AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE, CHANNEL_CONFIG_IN, AUDIO_FORMAT, minBufferSizeIn);

        int minBufferSizeOut = AudioTrack.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG_OUT, AUDIO_FORMAT);
        audioTrack = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AUDIO_FORMAT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(CHANNEL_CONFIG_OUT)
                        .build())
                .setBufferSizeInBytes(minBufferSizeOut)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();

        audioTrack.play();

        Request request = new Request.Builder().url(WS_URL).build();
        webSocket = client.newWebSocket(request, new WebSocketListener() {
            @Override
            public void onOpen(WebSocket webSocket, Response response) {
                Log.d(TAG, "WebSocket Opened");
                try {
                    JSONObject initMsg = new JSONObject();
                    initMsg.put("type", "conversation_initiation_client_data");
                    webSocket.send(initMsg.toString());
                } catch (Exception e) {
                    Log.e(TAG, "Init err", e);
                }
                
                isRecording.set(true);
                startRecording(minBufferSizeIn);
            }

            @Override
            public void onMessage(WebSocket webSocket, String text) {
                try {
                    JSONObject json = new JSONObject(text);
                    String type = json.optString("type");
                    
                    if ("audio".equals(type)) {
                        String b64 = json.optString("audio_event", json.optString("audio_chunk", json.optString("audio_b64")));
                        // Elevenlabs might send it as "audio_event" inside "audio" type or just "audio_b64".
                        // Standard ElevenLabs websocket response for conversational AI:
                        if (json.has("audio_event")) {
                            b64 = json.getJSONObject("audio_event").getString("audio_base_64");
                        }
                        if (b64 != null && !b64.isEmpty()) {
                            byte[] audioData = Base64.decode(b64, Base64.DEFAULT);
                            audioTrack.write(audioData, 0, audioData.length);
                        }
                    } else if ("agent_response".equals(type)) {
                        // AI is responding
                        if (stateListener != null) stateListener.onAgentSpeaking(true);
                    } else if ("user_transcript".equals(type) || "interruption".equals(type)) {
                        if (stateListener != null) stateListener.onAgentSpeaking(false);
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Message parse error", e);
                }
            }

            @Override
            public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                Log.e(TAG, "WebSocket Failure", t);
            }
        });
    }

    private void startRecording(int bufferSize) {
        recordingThread = new Thread(() -> {
            byte[] buffer = new byte[bufferSize];
            audioRecord.startRecording();
            while (isRecording.get()) {
                int read = audioRecord.read(buffer, 0, buffer.length);
                if (read > 0 && webSocket != null) {
                    String base64 = Base64.encodeToString(buffer, 0, read, Base64.NO_WRAP);
                    try {
                        JSONObject msg = new JSONObject();
                        msg.put("user_audio_chunk", base64);
                        webSocket.send(msg.toString());
                    } catch (Exception e) {
                        Log.e(TAG, "Send err", e);
                    }
                }
            }
            audioRecord.stop();
        });
        recordingThread.start();
    }

    public void stop() {
        isRecording.set(false);
        if (webSocket != null) {
            webSocket.close(1000, "User ended call");
            webSocket = null;
        }
        if (audioTrack != null) {
            audioTrack.stop();
            audioTrack.release();
            audioTrack = null;
        }
        if (audioRecord != null) {
            audioRecord.release();
            audioRecord = null;
        }
        client.dispatcher().executorService().shutdown();
    }
}
