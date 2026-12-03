package com.verbvibe.app;

import android.graphics.Color;
import android.media.AudioAttributes;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.View;
import android.webkit.JavascriptInterface;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.getcapacitor.BridgeActivity;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

public class MainActivity extends BridgeActivity {
    private TextToSpeech tts;
    private volatile boolean ttsReady = false;
    private final AtomicInteger uttCounter = new AtomicInteger(0);
    private volatile String activeUttId = "";
    private String currentLangTag = "en-IN";

    // Cold-start queue if user/auto-play speaks before TTS engine finishes initializing
    private volatile String pendingText = null;
    private volatile float pendingRate = 0.85f;
    private volatile float pendingPitch = 1.0f;
    private volatile String pendingLang = "en-IN";
    private volatile String pendingUttId = null;

    private void applyLocale(String langTag) {
        if (tts == null || langTag == null || langTag.trim().isEmpty()) return;
        String normalized = langTag.replace('_', '-');
        if (normalized.equalsIgnoreCase(currentLangTag)) return;

        Locale target = Locale.forLanguageTag(normalized);
        int res = tts.setLanguage(target);
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            int fallback = tts.setLanguage(new Locale("en", "IN"));
            if (fallback == TextToSpeech.LANG_MISSING_DATA || fallback == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.US);
            }
        }
        currentLangTag = normalized;
    }

    private void speakInternal(String text, float rate, float pitch, String langTag, String uttId) {
        if (tts == null || text == null || text.trim().isEmpty()) return;
        applyLocale(langTag);
        float safeRate = Math.max(0.4f, Math.min(2.0f, rate > 0 ? rate : 0.85f));
        float safePitch = Math.max(0.5f, Math.min(2.0f, pitch > 0 ? pitch : 1.0f));
        tts.setSpeechRate(safeRate);
        tts.setPitch(safePitch);

        activeUttId = uttId;
        Bundle params = new Bundle();
        params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, uttId);
        // QUEUE_FLUSH cleanly interrupts prior speech without needing tts.stop() beforehand
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, uttId);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setStatusBarColor(Color.parseColor("#0B0F19"));
        getWindow().setNavigationBarColor(Color.parseColor("#0B0F19"));
        View contentView = findViewById(android.R.id.content);
        if (contentView != null) {
            ViewCompat.setOnApplyWindowInsetsListener(contentView, (v, windowInsets) -> {
                Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(insets.left, insets.top, insets.right, insets.bottom);
                return WindowInsetsCompat.CONSUMED;
            });
        }

        tts = new TextToSpeech(getApplicationContext(), status -> {
            if (status == TextToSpeech.SUCCESS) {
                AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build();
                tts.setAudioAttributes(attrs);

                int res = tts.setLanguage(new Locale("en", "IN"));
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    int usRes = tts.setLanguage(Locale.US);
                    if (usRes == TextToSpeech.LANG_MISSING_DATA || usRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                        tts.setLanguage(Locale.getDefault());
                    }
                }
                ttsReady = true;

                if (pendingText != null && pendingUttId != null) {
                    String t = pendingText;
                    float r = pendingRate;
                    float p = pendingPitch;
                    String l = pendingLang;
                    String id = pendingUttId;
                    pendingText = null;
                    pendingUttId = null;
                    speakInternal(t, r, p, l, id);
                }
            }
        });

        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
                if (utteranceId == null || !utteranceId.equals(activeUttId)) return;
                runOnUiThread(() -> {
                    if (bridge != null && bridge.getWebView() != null) {
                        bridge.getWebView().evaluateJavascript(
                            "window.__onNativeTTSStart && window.__onNativeTTSStart();",
                            null
                        );
                    }
                });
            }

            @Override
            public void onRangeStart(String utteranceId, int start, int end, int frame) {
                if (utteranceId == null || !utteranceId.equals(activeUttId)) return;
                runOnUiThread(() -> {
                    if (bridge != null && bridge.getWebView() != null) {
                        bridge.getWebView().evaluateJavascript(
                            "window.__onNativeTTSBoundary && window.__onNativeTTSBoundary(" + start + "," + end + ");",
                            null
                        );
                    }
                });
            }

            @Override
            public void onDone(String utteranceId) {
                if (utteranceId == null || !utteranceId.equals(activeUttId)) return;
                runOnUiThread(() -> {
                    if (bridge != null && bridge.getWebView() != null) {
                        bridge.getWebView().evaluateJavascript(
                            "window.__onNativeTTSEnd && window.__onNativeTTSEnd();",
                            null
                        );
                    }
                });
            }

            @Override
            public void onError(String utteranceId) {
                onDone(utteranceId);
            }
        });

        if (this.bridge != null && this.bridge.getWebView() != null) {
            this.bridge.getWebView().addJavascriptInterface(new Object() {
                @JavascriptInterface
                public void speak(String text, float rate, float pitch) {
                    speakWithLang(text, rate, pitch, currentLangTag);
                }

                @JavascriptInterface
                public void speakWithLang(String text, float rate, float pitch, String langTag) {
                    if (text == null || text.trim().isEmpty()) return;
                    String uttId = "vv_utt_" + uttCounter.incrementAndGet();
                    if (!ttsReady || tts == null) {
                        pendingText = text;
                        pendingRate = rate;
                        pendingPitch = pitch;
                        pendingLang = (langTag != null && !langTag.isEmpty()) ? langTag : "en-IN";
                        pendingUttId = uttId;
                        return;
                    }
                    speakInternal(text, rate, pitch, langTag, uttId);
                }

                @JavascriptInterface
                public void stop() {
                    activeUttId = "";
                    pendingText = null;
                    if (tts != null) {
                        tts.stop();
                    }
                }
            }, "AndroidTTS");
        }
    }

    @Override
    public void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }
}