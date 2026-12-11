package com.sjb.patterntranslator;

import android.app.*;
import android.os.Bundle;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class MainActivity extends Activity implements TextToSpeech.OnInitListener {
    private static final int REQ_SPEECH = 100;
    private static final int REQ_IMAGE = 200;
    private static final int REQ_CSV = 300;

    private final int CORAL = Color.rgb(242,109,97);
    private final int PEACH = Color.rgb(255,239,232);
    private final int BORDER = Color.rgb(245,207,194);
    private final int TEXT = Color.rgb(72,56,52);
    private final int MUTED = Color.rgb(145,130,126);

    private LinearLayout root;
    private EditText input;
    private TextView imageState;
    private TextView noteView;
    private RadioGroup modeGroup;
    private Button translateButton;
    private final Map<String, TextView> resultViews = new LinkedHashMap<>();
    private final Map<String, String> resultTitles = new LinkedHashMap<>();

    private SharedPreferences prefs;
    private TextToSpeech tts;
    private byte[] selectedImage;
    private JSONObject lastResult;
    private String lastSource = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("pattern_ai_translator", MODE_PRIVATE);
        tts = new TextToSpeech(this, this);

        resultTitles.put("zh", "중국어(간체)");
        resultTitles.put("en", "영어");
        resultTitles.put("ja", "일본어");
        resultTitles.put("ko", "한국어 의미");

        buildUi();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.WHITE);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(34));
        scroll.addView(root, new ScrollView.LayoutParams(-1, -2));
        setContentView(scroll);

        LinearLayout titleRow = row();
        TextView icon = text("🧵", 26, TEXT, true);
        titleRow.addView(icon, new LinearLayout.LayoutParams(dp(42), -2));
        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        TextView title = text("패턴실무 AI 번역비서", 22, TEXT, true);
        TextView sub = text("일상 · 실무 · QC  |  중국어 · 영어 · 일본어", 12, MUTED, false);
        titleBox.addView(title);
        titleBox.addView(sub);
        titleRow.addView(titleBox, new LinearLayout.LayoutParams(0, -2, 1));
        Button settings = smallButton("설정");
        settings.setOnClickListener(v -> showSettings());
        titleRow.addView(settings);
        root.addView(titleRow);

        addSpace(14);

        TextView modeTitle = text("번역 모드", 13, MUTED, true);
        root.addView(modeTitle);
        modeGroup = new RadioGroup(this);
        modeGroup.setOrientation(RadioGroup.HORIZONTAL);
        String savedMode = prefs.getString("mode", "일상");
        for (String mode : new String[]{"일상","실무","QC"}) {
            RadioButton rb = new RadioButton(this);
            rb.setText(mode);
            rb.setTextSize(14);
            rb.setTextColor(TEXT);
            rb.setButtonTintList(android.content.res.ColorStateList.valueOf(CORAL));
            rb.setPadding(0,0,dp(18),0);
            if (mode.equals(savedMode)) rb.setChecked(true);
            modeGroup.addView(rb);
        }
        modeGroup.setOnCheckedChangeListener((g,id) -> prefs.edit().putString("mode", currentMode()).apply());
        root.addView(modeGroup);

        addSpace(8);

        LinearLayout inputCard = card(Color.WHITE);
        TextView inputLabel = text("AI 언어 감지 입력", 15, TEXT, true);
        inputCard.addView(inputLabel);

        input = new EditText(this);
        input.setHint("번역할 대화나 패턴/봉제 내용을 입력하세요.");
        input.setTextSize(16);
        input.setTextColor(TEXT);
        input.setHintTextColor(Color.rgb(175,160,155));
        input.setGravity(Gravity.TOP);
        input.setMinLines(5);
        input.setPadding(dp(14),dp(12),dp(14),dp(12));
        input.setBackground(roundDrawable(PEACH, dp(16), BORDER, 1));
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(-1, dp(150));
        inputLp.topMargin = dp(10);
        inputCard.addView(input, inputLp);

        LinearLayout actions = row();
        Button mic = smallButton("🎤 음성");
        Button photo = smallButton("📷 사진");
        Button clear = smallButton("지우기");
        mic.setOnClickListener(v -> startSpeech());
        photo.setOnClickListener(v -> pickImage());
        clear.setOnClickListener(v -> {
            input.setText("");
            selectedImage = null;
            imageState.setText("");
        });
        actions.addView(mic, new LinearLayout.LayoutParams(0, dp(44), 1));
        addGap(actions, 8);
        actions.addView(photo, new LinearLayout.LayoutParams(0, dp(44), 1));
        addGap(actions, 8);
        actions.addView(clear, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(-1, -2);
        actLp.topMargin = dp(10);
        inputCard.addView(actions, actLp);

        imageState = text("", 12, CORAL, false);
        LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(-1,-2);
        imgLp.topMargin = dp(5);
        inputCard.addView(imageState, imgLp);
        root.addView(inputCard);

        translateButton = new Button(this);
        translateButton.setText("자연스럽게 번역하기");
        translateButton.setTextSize(16);
        translateButton.setTextColor(Color.WHITE);
        translateButton.setTypeface(null, android.graphics.Typeface.BOLD);
        translateButton.setBackground(roundDrawable(CORAL, dp(14), CORAL, 0));
        translateButton.setOnClickListener(v -> translate());
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(-1, dp(54));
        btnLp.topMargin = dp(12);
        root.addView(translateButton, btnLp);

        noteView = text("", 12, CORAL, false);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(-1,-2);
        noteLp.topMargin = dp(8);
        root.addView(noteView, noteLp);

        for (Map.Entry<String,String> e : resultTitles.entrySet()) {
            addResultCard(e.getKey(), e.getValue());
        }

        LinearLayout bottom = row();
        Button history = smallButton("최근 기록");
        Button learned = smallButton("학습 표현");
        Button setup = smallButton("설정");
        history.setOnClickListener(v -> showHistory());
        learned.setOnClickListener(v -> showLearned());
        setup.setOnClickListener(v -> showSettings());
        bottom.addView(history, new LinearLayout.LayoutParams(0,dp(48),1));
        addGap(bottom,8);
        bottom.addView(learned, new LinearLayout.LayoutParams(0,dp(48),1));
        addGap(bottom,8);
        bottom.addView(setup, new LinearLayout.LayoutParams(0,dp(48),1));
        LinearLayout.LayoutParams bottomLp = new LinearLayout.LayoutParams(-1,-2);
        bottomLp.topMargin = dp(14);
        root.addView(bottom, bottomLp);

        TextView foot = text("v1.0 · 수정한 번역은 이 휴대폰에 저장되어 다음 번역에 반영됩니다.", 11, MUTED, false);
        foot.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(-1,-2);
        footLp.topMargin = dp(12);
        root.addView(foot, footLp);
    }

    private void addResultCard(String lang, String title) {
        LinearLayout card = card(Color.WHITE);
        LinearLayout header = row();
        TextView label = text(title, 15, TEXT, true);
        header.addView(label, new LinearLayout.LayoutParams(0,-2,1));

        Button copy = tinyButton("복사");
        Button speak = tinyButton("듣기");
        Button correct = tinyButton("수정학습");
        header.addView(copy);
        addGap(header,4);
        header.addView(speak);
        addGap(header,4);
        header.addView(correct);
        card.addView(header);

        TextView result = text("번역 결과가 여기에 표시됩니다.", 16, TEXT, false);
        result.setPadding(dp(14),dp(13),dp(14),dp(13));
        result.setBackground(roundDrawable(PEACH, dp(14), BORDER, 1));
        result.setTextIsSelectable(true);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1,-2);
        rlp.topMargin = dp(8);
        card.addView(result, rlp);
        resultViews.put(lang, result);

        copy.setOnClickListener(v -> copyText(result.getText().toString()));
        speak.setOnClickListener(v -> speak(lang, result.getText().toString()));
        correct.setOnClickListener(v -> editAndLearn(lang, title, result));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin = dp(10);
        root.addView(card, lp);
    }

    private void translate() {
        String text = input.getText().toString().trim();
        if (text.isEmpty() && selectedImage == null) {
            toast("번역할 문장이나 사진을 넣어주세요.");
            return;
        }

        String apiKey = prefs.getString("api_key", "").trim();
        if (apiKey.isEmpty()) {
            toast("처음 한 번 API 키를 설정해 주세요.");
            showSettings();
            return;
        }

        hideKeyboard();
        translateButton.setEnabled(false);
        translateButton.setText("번역 중…");
        noteView.setText("");
        lastSource = text.isEmpty() ? "[사진 번역]" : text;

        String model = prefs.getString("model", "gpt-6.1-terra");
        String mode = currentMode();
        String learned = buildLearnedPrompt();
        String customTerms = prefs.getString("custom_terms", "");
        if (customTerms.length() > 8000) customTerms = customTerms.substring(0,8000);

        OpenAIClient.translate(apiKey, model,
                PromptBuilder.system(mode, learned, customTerms),
                text, selectedImage,
                new OpenAIClient.Callback() {
                    @Override public void onSuccess(JSONObject result) {
                        runOnUiThread(() -> {
                            translateButton.setEnabled(true);
                            translateButton.setText("자연스럽게 번역하기");
                            lastResult = result;
                            for (String k : resultViews.keySet()) {
                                String v = result.optString(k, "");
                                if (!v.isBlank()) resultViews.get(k).setText(v);
                            }
                            String note = result.optString("note", "");
                            noteView.setText(note.isBlank() ? "" : "뉘앙스: " + note);
                            saveHistory(lastSource, mode, result);
                        });
                    }

                    @Override public void onError(String message) {
                        runOnUiThread(() -> {
                            translateButton.setEnabled(true);
                            translateButton.setText("자연스럽게 번역하기");
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("번역 오류")
                                    .setMessage(message + "\n\n설정에서 API 키와 모델명을 확인해 주세요.")
                                    .setPositiveButton("설정", (d,w) -> showSettings())
                                    .setNegativeButton("닫기", null)
                                    .show();
                        });
                    }
                });
    }

    private void startSpeech() {
        try {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_PROMPT, "말씀하세요");
            startActivityForResult(i, REQ_SPEECH);
        } catch (Exception e) {
            toast("이 휴대폰에서 음성 입력을 사용할 수 없습니다.");
        }
    }

    private void pickImage() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(i, "번역할 사진 선택"), REQ_IMAGE);
    }

    private void pickCsv() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, REQ_CSV);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;

        if (requestCode == REQ_SPEECH) {
            ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty()) input.setText(results.get(0));
        } else if (requestCode == REQ_IMAGE) {
            Uri uri = data.getData();
            try {
                selectedImage = loadCompressedImage(uri);
                imageState.setText("사진이 선택되었습니다. 문장을 비워두고 번역해도 됩니다.");
            } catch (Exception e) {
                toast("사진을 읽지 못했습니다.");
            }
        } else if (requestCode == REQ_CSV) {
            try {
                String csv = readText(data.getData());
                prefs.edit().putString("custom_terms", csv).apply();
                toast("봉제 용어 파일을 저장했습니다.");
            } catch (Exception e) {
                toast("용어 파일을 읽지 못했습니다.");
            }
        }
    }

    private byte[] loadCompressedImage(Uri uri) throws Exception {
        if (uri == null) return null;
        Bitmap bitmap;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(in);
        }
        if (bitmap == null) throw new IOException("decode failed");
        int w = bitmap.getWidth(), h = bitmap.getHeight();
        int max = Math.max(w,h);
        if (max > 1600) {
            float scale = 1600f/max;
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, Math.max(1,(int)(w*scale)),
                    Math.max(1,(int)(h*scale)), true);
            if (scaled != bitmap) bitmap.recycle();
            bitmap = scaled;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out);
        bitmap.recycle();
        return out.toByteArray();
    }

    private String readText(Uri uri) throws Exception {
        if (uri == null) return "";
        try (InputStream in = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n=in.read(buf))>0) {
                if (out.size() > 1024*1024) break;
                out.write(buf,0,n);
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20),dp(8),dp(20),0);

        EditText key = new EditText(this);
        key.setHint("OpenAI API Key (sk-...)");
        key.setText(prefs.getString("api_key",""));
        key.setSingleLine(true);
        key.setInputType(android.text.InputType.TYPE_CLASS_TEXT |
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(key);

        EditText model = new EditText(this);
        model.setHint("모델명");
        model.setText(prefs.getString("model","gpt-6.1-terra"));
        model.setSingleLine(true);
        box.addView(model);

        TextView info = text("API 키는 이 휴대폰에만 저장됩니다. ChatGPT Plus 로그인 공유는 현재 참여 파트너 앱에 한해 제공됩니다.", 12, MUTED, false);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1,-2);
        ilp.topMargin = dp(8);
        box.addView(info, ilp);

        Button importTerms = smallButton("CSV/용어 파일 가져오기");
        importTerms.setOnClickListener(v -> pickCsv());
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1,dp(46));
        tlp.topMargin = dp(10);
        box.addView(importTerms, tlp);

        TextView termStatus = text(
                prefs.getString("custom_terms","").isBlank() ? "추가 용어 파일: 없음" : "추가 용어 파일: 저장됨",
                12, MUTED, false);
        box.addView(termStatus);

        new AlertDialog.Builder(this)
                .setTitle("설정")
                .setView(box)
                .setPositiveButton("저장", (d,w) -> {
                    prefs.edit()
                            .putString("api_key", key.getText().toString().trim())
                            .putString("model", model.getText().toString().trim())
                            .apply();
                    toast("설정을 저장했습니다.");
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void editAndLearn(String lang, String title, TextView resultView) {
        String current = resultView.getText().toString();
        if (current.startsWith("번역 결과")) {
            toast("먼저 번역해 주세요.");
            return;
        }
        EditText edit = new EditText(this);
        edit.setText(current);
        edit.setMinLines(4);
        edit.setGravity(Gravity.TOP);
        edit.setPadding(dp(14),dp(12),dp(14),dp(12));

        new AlertDialog.Builder(this)
                .setTitle(title + " 수정 학습")
                .setMessage("현지인이 더 자연스럽게 쓰는 표현으로 직접 고치면, 다음 번역부터 참고합니다.")
                .setView(edit)
                .setPositiveButton("저장", (d,w) -> {
                    String corrected = edit.getText().toString().trim();
                    if (!corrected.isBlank()) {
                        resultView.setText(corrected);
                        saveLearned(lastSource, lang, corrected, currentMode());
                        toast("다음 번역에 반영하도록 저장했습니다.");
                    }
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void saveLearned(String source, String lang, String corrected, String mode) {
        try {
            JSONArray arr = new JSONArray(prefs.getString("learned","[]"));
            JSONObject o = new JSONObject();
            o.put("source", source);
            o.put("lang", lang);
            o.put("corrected", corrected);
            o.put("mode", mode);
            o.put("time", System.currentTimeMillis());
            arr.put(o);
            while (arr.length() > 50) arr.remove(0);
            prefs.edit().putString("learned", arr.toString()).apply();
        } catch (Exception ignore) {}
    }

    private String buildLearnedPrompt() {
        StringBuilder sb = new StringBuilder();
        try {
            JSONArray arr = new JSONArray(prefs.getString("learned","[]"));
            int start = Math.max(0, arr.length()-20);
            for (int i=start; i<arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                sb.append("- [").append(o.optString("mode")).append("/")
                        .append(o.optString("lang")).append("] ")
                        .append(o.optString("source")).append(" => ")
                        .append(o.optString("corrected")).append("\n");
            }
        } catch (Exception ignore) {}
        return sb.toString();
    }

    private void showLearned() {
        StringBuilder sb = new StringBuilder();
        try {
            JSONArray arr = new JSONArray(prefs.getString("learned","[]"));
            for (int i=arr.length()-1; i>=0; i--) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                sb.append("[").append(o.optString("mode")).append(" / ")
                        .append(resultTitles.getOrDefault(o.optString("lang"),o.optString("lang")))
                        .append("]\n")
                        .append(o.optString("source")).append("\n→ ")
                        .append(o.optString("corrected")).append("\n\n");
            }
        } catch (Exception ignore) {}
        if (sb.length()==0) sb.append("아직 저장한 수정 표현이 없습니다.");

        new AlertDialog.Builder(this)
                .setTitle("학습한 표현")
                .setMessage(sb.toString())
                .setPositiveButton("닫기", null)
                .setNegativeButton("전체 삭제", (d,w) -> {
                    prefs.edit().putString("learned","[]").apply();
                    toast("학습 표현을 삭제했습니다.");
                })
                .show();
    }

    private void saveHistory(String source, String mode, JSONObject result) {
        try {
            JSONArray arr = new JSONArray(prefs.getString("history","[]"));
            JSONObject o = new JSONObject();
            o.put("source",source);
            o.put("mode",mode);
            o.put("result",result);
            o.put("time",System.currentTimeMillis());
            arr.put(o);
            while (arr.length()>30) arr.remove(0);
            prefs.edit().putString("history",arr.toString()).apply();
        } catch (Exception ignore) {}
    }

    private void showHistory() {
        StringBuilder sb = new StringBuilder();
        try {
            JSONArray arr = new JSONArray(prefs.getString("history","[]"));
            int count = 0;
            for (int i=arr.length()-1; i>=0 && count<12; i--,count++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                JSONObject r = o.optJSONObject("result");
                sb.append("[").append(o.optString("mode")).append("] ")
                        .append(o.optString("source")).append("\n")
                        .append("中 ").append(r==null?"":r.optString("zh")).append("\n")
                        .append("EN ").append(r==null?"":r.optString("en")).append("\n")
                        .append("日 ").append(r==null?"":r.optString("ja")).append("\n\n");
            }
        } catch (Exception ignore) {}
        if (sb.length()==0) sb.append("최근 번역 기록이 없습니다.");

        new AlertDialog.Builder(this)
                .setTitle("최근 기록")
                .setMessage(sb.toString())
                .setPositiveButton("닫기", null)
                .setNegativeButton("전체 삭제", (d,w) -> {
                    prefs.edit().putString("history","[]").apply();
                    toast("기록을 삭제했습니다.");
                })
                .show();
    }

    private void copyText(String s) {
        ClipboardManager cm = (ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("번역", s));
        toast("복사했습니다.");
    }

    private void speak(String lang, String s) {
        if (tts == null || s.isBlank()) return;
        Locale locale;
        switch (lang) {
            case "zh": locale = Locale.SIMPLIFIED_CHINESE; break;
            case "ja": locale = Locale.JAPANESE; break;
            case "en": locale = Locale.US; break;
            default: locale = Locale.KOREAN;
        }
        tts.setLanguage(locale);
        tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "translation");
    }

    @Override public void onInit(int status) {}

    @Override protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }

    private String currentMode() {
        int id = modeGroup.getCheckedRadioButtonId();
        if (id == -1) return "일상";
        RadioButton rb = findViewById(id);
        return rb == null ? "일상" : rb.getText().toString();
    }

    private LinearLayout card(int color) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(14),dp(14),dp(14),dp(14));
        l.setBackground(roundDrawable(color, dp(18), BORDER, 1));
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD);
        return t;
    }

    private Button smallButton(String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(12);
        b.setTextColor(TEXT);
        b.setAllCaps(false);
        b.setPadding(dp(9),0,dp(9),0);
        b.setBackground(roundDrawable(PEACH, dp(12), BORDER, 1));
        return b;
    }

    private Button tinyButton(String s) {
        Button b = smallButton(s);
        b.setTextSize(10);
        b.setMinHeight(0);
        b.setMinWidth(0);
        b.setHeight(dp(36));
        return b;
    }

    private GradientDrawable roundDrawable(int fill, int radius, int stroke, int strokeWidth) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        if (strokeWidth > 0) g.setStroke(dp(strokeWidth), stroke);
        return g;
    }

    private void addSpace(int d) {
        Space s = new Space(this);
        root.addView(s, new LinearLayout.LayoutParams(1,dp(d)));
    }

    private void addGap(LinearLayout row, int d) {
        Space s = new Space(this);
        row.addView(s, new LinearLayout.LayoutParams(dp(d),1));
    }

    private int dp(int v) {
        return (int)(v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String s) {
        Toast.makeText(this,s,Toast.LENGTH_SHORT).show();
    }

    private void hideKeyboard() {
        View v = getCurrentFocus();
        if (v != null) {
            InputMethodManager imm=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
            imm.hideSoftInputFromWindow(v.getWindowToken(),0);
        }
    }
}
