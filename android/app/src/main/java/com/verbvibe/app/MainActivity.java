package com.verbvibe.app;




import android.Manifest;
import android.content.pm.PackageManager;
import android.webkit.PermissionRequest;
import android.webkit.WebView;
import com.getcapacitor.BridgeWebChromeClient;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import android.content.Context;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.widget.Toast;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.activity.OnBackPressedCallback;
import com.getcapacitor.BridgeActivity;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

public class MainActivity extends BridgeActivity {
    private TextToSpeech tts;
    private volatile boolean ttsReady = false;
    private volatile boolean ttsFailed = false;
    private final AtomicInteger uttCounter = new AtomicInteger(0);
    private volatile String activeUttId = "";
    private String currentLangTag = "en-IN";

    private final Object ttsLock = new Object();
    private volatile String pendingText = null;
    private volatile float pendingRate = 0.85f;
    private volatile float pendingPitch = 1.0f;
    private volatile String pendingLang = "en-IN";
    private volatile String pendingUttId = null;

    private void initTtsEngine(String preferredEngine) {
        TextToSpeech.OnInitListener listener = status -> {
            if (status == TextToSpeech.SUCCESS && tts != null) {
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
                attachTtsListener();
                String t = null;
                float r = 0.85f;
                float p = 1.0f;
                String l = "en-IN";
                String id = null;
                synchronized (ttsLock) {
                    ttsReady = true;
                    ttsFailed = false;
                    if (pendingText != null && pendingUttId != null) {
                        t = pendingText;
                        r = pendingRate;
                        p = pendingPitch;
                        l = pendingLang;
                        id = pendingUttId;
                        pendingText = null;
                        pendingUttId = null;
                    }
                }
                runOnUiThread(() -> {
                    if (bridge != null && bridge.getWebView() != null) {
                        bridge.getWebView().evaluateJavascript(
                            "window.__onNativeTTSReady && window.__onNativeTTSReady();",
                            null
                        );
                    }
                });
                if (t != null && id != null) {
                    speakInternal(t, r, p, l, id);
                }
            } else if (preferredEngine != null) {
                // Retry with system default TTS engine if Google TTS package isn't installed
                initTtsEngine(null);
            } else {
                ttsFailed = true;
            }
        };

        if (preferredEngine != null) {
            tts = new TextToSpeech(this, listener, preferredEngine);
        } else {
            tts = new TextToSpeech(this, listener);
        }
    }

    private void attachTtsListener() {
        if (tts == null) return;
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
    }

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

        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am != null && am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
            runOnUiThread(() -> Toast.makeText(this, "Turn up Media Volume to hear pronunciation", Toast.LENGTH_SHORT).show());
        }

        applyLocale(langTag);
        float safeRate = Math.max(0.4f, Math.min(2.0f, rate > 0 ? rate : 0.85f));
        float safePitch = Math.max(0.5f, Math.min(2.0f, pitch > 0 ? pitch : 1.0f));
        tts.setSpeechRate(safeRate);
        tts.setPitch(safePitch);

        activeUttId = uttId;
        Bundle params = new Bundle();
        params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, uttId);
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, uttId);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                WebView wv = (bridge != null) ? bridge.getWebView() : null;
                if (wv != null) {
                    wv.evaluateJavascript(
                        "(function(){ return (typeof window.vvHandleAndroidBack === 'function' && window.vvHandleAndroidBack()) ? 'true' : 'false'; })();",
                        result -> {
                            if (result == null || !result.contains("true")) {
                                setEnabled(false);
                                getOnBackPressedDispatcher().onBackPressed();
                                setEnabled(true);
                            }
                        }
                    );
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                    setEnabled(true);
                }
            }
        });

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

        initTtsEngine("com.google.android.tts");

        if (this.bridge != null && this.bridge.getWebView() != null) {
            this.bridge.getWebView().setWebChromeClient(new BridgeWebChromeClient(this.bridge) {
                @Override
                public void onPermissionRequest(final PermissionRequest request) {
                    runOnUiThread(() -> request.deny());
                }
            });
            this.bridge.getWebView().addJavascriptInterface(new Object() {
                @JavascriptInterface
                public void speak(String text, float rate, float pitch) {
                    speakWithLang(text, rate, pitch, currentLangTag);
                }

                @JavascriptInterface
                public boolean isReady() {
                    return ttsReady;
                }

                @JavascriptInterface
                public void speakWithLang(String text, float rate, float pitch, String langTag) {
                    if (text == null || text.trim().isEmpty()) return;
                    if (ttsFailed) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Enable Speech Services by Google in Android Settings", Toast.LENGTH_LONG).show());
                        return;
                    }
                    String uttId = "vv_utt_" + uttCounter.incrementAndGet();
                    synchronized (ttsLock) {
                        if (!ttsReady || tts == null) {
                            pendingText = text;
                            pendingRate = rate;
                            pendingPitch = pitch;
                            pendingLang = (langTag != null && !langTag.isEmpty()) ? langTag : "en-IN";
                            pendingUttId = uttId;
                            return;
                        }
                    }
                    speakInternal(text, rate, pitch, langTag, uttId);
                }

                @JavascriptInterface
                public void stop() {
                    activeUttId = "";
                    synchronized (ttsLock) {
                        pendingText = null;
                        pendingUttId = null;
                    }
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