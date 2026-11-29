package com.workbuddy.chatsum;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;

/** 高级设置：API / Zip 解析 / 提示词 / 分段 / 字数 / 合并。 */
public class SettingsActivity extends Activity {

    private P p;
    private Prefs prefs;
    private EditText baseEdit, keyEdit, modelEdit;
    private TextView balanceText, promptState;
    private final boolean[] spinnerInit = {false};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Prefs.load(this);
        p = P.obtain(this);

        getWindow().setStatusBarColor(p.bg);
        getWindow().setNavigationBarColor(p.bg);
        if (!p.night) {
            int flags = 0;
            if (Build.VERSION.SDK_INT >= 23) flags |= 0x00002000;
            if (Build.VERSION.SDK_INT >= 26) flags |= 0x00000010;
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }

        final int pad = Ui.dp(this, 20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.bg);
        root.setPadding(pad, pad, pad, pad);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(pad, pad + insets.getSystemWindowInsetTop(),
                    pad, pad + insets.getSystemWindowInsetBottom());
            return insets;
        });

        LinearLayout header = Ui.row(this);
        TextView back = Ui.text(this, "←", 26, p.textPrimary);
        back.setPadding(0, 0, Ui.dp(this, 16), 0);
        back.setOnClickListener(v -> finish());
        header.addView(back);
        TextView title = Ui.text(this, "高级设置", 24, p.textPrimary);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        header.addView(title);
        root.addView(header);

        ScrollView sv = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        // ================= API 设置 =================
        LinearLayout apiCard = Ui.card(this, p.digitBg);
        apiCard.addView(Ui.title(this, "接入 API 设置", p.textPrimary));

        apiCard.addView(Ui.label(this, "API 供应商", p.textSecondary));
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> spa = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, Prefs.PROVIDERS);
        spa.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(spa);
        spinner.setSelection(prefs.provider);
        apiCard.addView(spinner);

        apiCard.addView(Ui.label(this, "Base URL", p.textSecondary));
        baseEdit = Ui.input(this, "https://…/v1", p.bg, p.textPrimary, p.textSecondary);
        baseEdit.setText(prefs.base);
        apiCard.addView(baseEdit);

        apiCard.addView(Ui.label(this, "API Key", p.textSecondary));
        keyEdit = Ui.input(this, "sk-…", p.bg, p.textPrimary, p.textSecondary);
        keyEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        keyEdit.setText(prefs.key);
        apiCard.addView(keyEdit);

        apiCard.addView(Ui.label(this, "模型", p.textSecondary));
        modelEdit = Ui.input(this, "模型名称", p.bg, p.textPrimary, p.textSecondary);
        modelEdit.setText(prefs.model);
        apiCard.addView(modelEdit);
        Button modelsBtn = Ui.button(this, "自动获取模型列表", p.funcBg, p.funcText, p.ripple);
        modelsBtn.setOnClickListener(v -> fetchModels());
        LinearLayout.LayoutParams modelsLp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 44));
        modelsLp.setMargins(0, Ui.dp(this, 10), 0, 0);
        apiCard.addView(modelsBtn, modelsLp);

        LinearLayout balanceRow = Ui.row(this);
        balanceRow.setPadding(0, Ui.dp(this, 16), 0, 0);
        Button balanceBtn = Ui.button(this, "查询余额", p.opBg, p.opText, p.ripple);
        balanceBtn.setOnClickListener(v -> queryBalance());
        balanceRow.addView(balanceBtn, new LinearLayout.LayoutParams(-2, Ui.dp(this, 44)));
        balanceText = Ui.text(this, "", 13, p.textSecondary);
        balanceText.setPadding(Ui.dp(this, 14), 0, 0, 0);
        balanceRow.addView(balanceText, new LinearLayout.LayoutParams(0, -2, 1f));
        apiCard.addView(balanceRow);
        content.addView(apiCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (!spinnerInit[0]) {
                    spinnerInit[0] = true;
                    return;
                }
                prefs.provider = position;
                if (position < Prefs.BASES.length - 1) {
                    baseEdit.setText(Prefs.BASES[position]);
                    modelEdit.setText(Prefs.MODELS[position]);
                } else {
                    baseEdit.setText("");
                    modelEdit.setText("");
                }
                balanceText.setText("");
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        // ================= Zip 解析设置 =================
        LinearLayout zipCard = Ui.card(this, p.digitBg);
        zipCard.addView(Ui.title(this, "Zip 解析设置", p.textPrimary));
        TextView zipDesc = Ui.text(this,
                "本地解析已适配 DeepSeek 导出格式；AI 分析可进一步识别未知平台的对话文件与标题，"
                        + "也可在主界面手动点击「AI 分析 zip 文件结构」。",
                12, p.textSecondary);
        zipDesc.setPadding(0, Ui.dp(this, 8), 0, 0);
        zipCard.addView(zipDesc);
        Switch autoAi = makeSwitch("上传后自动使用 AI 分析结构", prefs.autoAiAnalyze);
        autoAi.setOnCheckedChangeListener((b, checked) -> prefs.autoAiAnalyze = checked);
        zipCard.addView(autoAi, Ui.margins(0, Ui.dp(this, 8), 0, 0));
        Switch historySwitch = makeSwitch("包含修改前的历史版本（不推荐）", prefs.includeHistory);
        historySwitch.setOnCheckedChangeListener((b, checked) -> prefs.includeHistory = checked);
        zipCard.addView(historySwitch, Ui.margins(0, Ui.dp(this, 4), 0, 0));
        TextView historyDesc = Ui.text(this,
                "关闭时只总结 current_message_id 对应的最终分支。开启后，被编辑或重新生成替换的旧消息也会总结；"
                        + "修改通常是为了纠正错误，旧版本可能让总结产生偏差，因此不建议启用。",
                12, p.textSecondary);
        historyDesc.setPadding(0, 0, 0, Ui.dp(this, 4));
        zipCard.addView(historyDesc);
        content.addView(zipCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 提示词设置 =================
        LinearLayout promptCard = Ui.card(this, p.digitBg);
        promptCard.addView(Ui.title(this, "总结对话提示词设置", p.textPrimary));
        TextView desc = Ui.text(this, "导入自定义文本文件作为总结提示词；不导入时默认使用内置提示词。",
                13, p.textSecondary);
        desc.setPadding(0, Ui.dp(this, 8), 0, 0);
        promptCard.addView(desc);
        promptState = Ui.text(this, "", 13, p.primary);
        promptState.setPadding(0, Ui.dp(this, 10), 0, 0);
        promptCard.addView(promptState);

        LinearLayout btnRow = Ui.row(this);
        btnRow.setPadding(0, Ui.dp(this, 14), 0, 0);
        Button importBtn = Ui.button(this, "导入自定义文件", p.opBg, p.opText, p.ripple);
        importBtn.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("text/plain");
            startActivityForResult(i, 3);
        });
        btnRow.addView(importBtn, new LinearLayout.LayoutParams(-2, Ui.dp(this, 44)));
        Button resetBtn = Ui.button(this, "恢复内置", p.funcBg, p.funcText, p.ripple);
        resetBtn.setOnClickListener(v -> {
            prefs.prompt = null;
            prefs.promptName = null;
            updatePromptState();
            toast("已恢复内置提示词");
        });
        LinearLayout.LayoutParams resetLp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 44));
        resetLp.setMargins(Ui.dp(this, 12), 0, 0, 0);
        btnRow.addView(resetBtn, resetLp);
        promptCard.addView(btnRow);
        content.addView(promptCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 风格与迁移设置 =================
        LinearLayout styleCard = Ui.card(this, p.digitBg);
        styleCard.addView(Ui.title(this, "风格与迁移设置", p.textPrimary));
        TextView styleDesc = Ui.text(this,
                "以下附加区块会写入总结 TXT，方便把文件发到新对话后延续原对话的风格与背景。",
                12, p.textSecondary);
        styleDesc.setPadding(0, Ui.dp(this, 8), 0, 0);
        styleCard.addView(styleDesc);
        Switch styleSwitch = makeSwitch("模仿 AI 说话风格", prefs.extractStyle);
        styleSwitch.setOnCheckedChangeListener((b, checked) -> prefs.extractStyle = checked);
        styleCard.addView(styleSwitch, Ui.margins(0, Ui.dp(this, 6), 0, 0));
        TextView styleHint = Ui.text(this,
                "分析最终分支最后几条 AI 回复，提取人设、称呼、语气、口癖、动作描写和回复格式。",
                12, p.textSecondary);
        styleCard.addView(styleHint);
        Switch profileSwitch = makeSwitch("总结提到过的信息", prefs.includeProfile);
        profileSwitch.setOnCheckedChangeListener((b, checked) -> prefs.includeProfile = checked);
        styleCard.addView(profileSwitch, Ui.margins(0, Ui.dp(this, 4), 0, 0));
        TextView profileHint = Ui.text(this,
                "提取明确提到的个人信息、设备型号、偏好、行程安排等；只从最终分支提取，不推测、不采用废弃版本。"
                        + "可能包含敏感信息，请谨慎分享 TXT。",
                12, p.textSecondary);
        profileHint.setPadding(0, 0, 0, Ui.dp(this, 4));
        styleCard.addView(profileHint);
        content.addView(styleCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 分段启用设置 =================
        LinearLayout segCard = Ui.card(this, p.digitBg);
        segCard.addView(Ui.title(this, "分段启用设置", p.textPrimary));
        Switch segSwitch = makeSwitch("启用分段总结", prefs.segmentEnabled);
        segCard.addView(segSwitch, Ui.margins(0, Ui.dp(this, 8), 0, 0));
        TextView segRule = Ui.text(this,
                "关闭后不启用分段；但单个 json 文件大于 1 MB 时会强制分段，避免超出模型上下文。",
                12, p.textSecondary);
        segRule.setPadding(0, Ui.dp(this, 4), 0, 0);
        segCard.addView(segRule);

        final TextView segText = Ui.text(this, "", 14, p.primary);
        segText.setPadding(0, Ui.dp(this, 12), 0, 0);
        segCard.addView(segText);
        SeekBar segSeek = new SeekBar(this);
        segSeek.setMax(19); // 1~20 段
        segSeek.setProgress(Math.min(20, Math.max(1, prefs.segments)) - 1);
        segSeek.setEnabled(prefs.segmentEnabled);
        segText.setText("总结段数：" + (segSeek.getProgress() + 1) + " 段");
        segSeek.setOnSeekBarChangeListener(simpleSeek(v -> {
            prefs.segments = v + 1;
            segText.setText("总结段数：" + prefs.segments + " 段");
        }));
        segCard.addView(segSeek, Ui.margins(0, Ui.dp(this, 8), 0, 0));
        segSwitch.setOnCheckedChangeListener((b, checked) -> {
            prefs.segmentEnabled = checked;
            segSeek.setEnabled(checked);
        });
        content.addView(segCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 总结对话字数设置 =================
        LinearLayout lenCard = Ui.card(this, p.digitBg);
        lenCard.addView(Ui.title(this, "总结对话字数设置", p.textPrimary));

        final TextView perSegText = Ui.text(this, "", 14, p.primary);
        perSegText.setPadding(0, Ui.dp(this, 12), 0, 0);
        lenCard.addView(perSegText);
        SeekBar perSegSeek = new SeekBar(this);
        perSegSeek.setMax(99); // 100~10000，步进 100
        perSegSeek.setProgress(Math.min(99, Math.max(0, prefs.perSegChars / 100 - 1)));
        perSegText.setText("每一段总结字数：约 " + prefs.perSegChars + " 字");
        perSegSeek.setOnSeekBarChangeListener(simpleSeek(v -> {
            prefs.perSegChars = (v + 1) * 100;
            perSegText.setText("每一段总结字数：约 " + prefs.perSegChars + " 字");
        }));
        lenCard.addView(perSegSeek, Ui.margins(0, Ui.dp(this, 4), 0, 0));

        final TextView totalText = Ui.text(this, "", 14, p.primary);
        totalText.setPadding(0, Ui.dp(this, 12), 0, 0);
        lenCard.addView(totalText);
        SeekBar totalSeek = new SeekBar(this);
        totalSeek.setMax(99); // 1000~100000，步进 1000
        totalSeek.setProgress(Math.min(99, Math.max(0, prefs.totalChars / 1000 - 1)));
        totalText.setText("最后总结总字数：约 " + prefs.totalChars + " 字（用于合并大总结）");
        totalSeek.setOnSeekBarChangeListener(simpleSeek(v -> {
            prefs.totalChars = (v + 1) * 1000;
            totalText.setText("最后总结总字数：约 " + prefs.totalChars + " 字（用于合并大总结）");
        }));
        lenCard.addView(totalSeek, Ui.margins(0, Ui.dp(this, 4), 0, 0));
        TextView lenNote = Ui.text(this, "字数要求通过 <output_length> 标签发给模型，为软约束，模型会尽量遵守。",
                12, p.textSecondary);
        lenNote.setPadding(0, Ui.dp(this, 8), 0, 0);
        lenCard.addView(lenNote);
        content.addView(lenCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 分段合并设置 =================
        LinearLayout mergeCard = Ui.card(this, p.digitBg);
        mergeCard.addView(Ui.title(this, "分段合并设置", p.textPrimary));
        Switch mergeSwitch = makeSwitch("合并为大总结", prefs.mergeResults);
        mergeSwitch.setOnCheckedChangeListener((b, checked) -> prefs.mergeResults = checked);
        mergeCard.addView(mergeSwitch, Ui.margins(0, Ui.dp(this, 8), 0, 0));
        TextView mergeDesc = Ui.text(this,
                "开启后：模型先逐段总结对话，再把各段总结合并为一个大总结（受总字数约束）。\n"
                        + "关闭后：仅把各段总结按顺序拼接。",
                12, p.textSecondary);
        mergeDesc.setPadding(0, Ui.dp(this, 4), 0, 0);
        mergeCard.addView(mergeDesc);
        content.addView(mergeCard, Ui.margins(0, Ui.dp(this, 16), 0, Ui.dp(this, 8)));

        updatePromptState();
        setContentView(root);
    }

    private Switch makeSwitch(String label, boolean checked) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(15);
        s.setTextColor(p.textPrimary);
        s.setChecked(checked);
        s.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        return s;
    }

    private interface SeekCallback {
        void onProgress(int v);
    }

    private SeekBar.OnSeekBarChangeListener simpleSeek(SeekCallback cb) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                cb.onProgress(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        };
    }

    private void updatePromptState() {
        promptState.setText(prefs.prompt == null
                ? "当前：内置提示词"
                : "当前：自定义 · " + prefs.promptName);
    }

    private void queryBalance() {
        syncFromViews();
        if (prefs.key.trim().isEmpty()) {
            toast("请先填写 API Key");
            return;
        }
        balanceText.setText("查询中…");
        new Thread(() -> {
            try {
                final String r = Summarizer.balance(prefs);
                runOnUiThread(() -> balanceText.setText(r));
            } catch (Exception e) {
                runOnUiThread(() -> balanceText.setText("查询失败：" + e.getMessage()));
            }
        }).start();
    }

    private void fetchModels() {
        syncFromViews();
        if (prefs.key.trim().isEmpty()) {
            toast("请先填写 API Key");
            return;
        }
        if (prefs.base.trim().isEmpty()) {
            toast("请先填写 Base URL");
            return;
        }
        toast("正在获取模型列表…");
        new Thread(() -> {
            try {
                final java.util.ArrayList<String> ids = Summarizer.models(prefs);
                runOnUiThread(() -> {
                    String[] items = ids.toArray(new String[0]);
                    new android.app.AlertDialog.Builder(this)
                            .setTitle("选择模型（共 " + ids.size() + " 个）")
                            .setItems(items, (d, which) -> {
                                modelEdit.setText(items[which]);
                                toast("已选择 " + items[which]);
                            })
                            .setNegativeButton("取消", null)
                            .show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast("获取模型列表失败：" + e.getMessage()));
            }
        }).start();
    }

    private void syncFromViews() {
        prefs.base = baseEdit.getText().toString().trim();
        prefs.key = keyEdit.getText().toString().trim();
        prefs.model = modelEdit.getText().toString().trim();
    }

    @Override
    protected void onPause() {
        syncFromViews();
        prefs.save(this);
        super.onPause();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 3 && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                InputStream in = getContentResolver().openInputStream(uri);
                BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null && sb.length() < 65536) {
                    sb.append(line).append("\n");
                }
                r.close();
                if (sb.toString().trim().isEmpty()) {
                    toast("文件内容为空");
                    return;
                }
                prefs.prompt = sb.toString().trim();
                prefs.promptName = displayName(uri);
                updatePromptState();
                toast("已导入自定义提示词");
            } catch (Exception e) {
                toast("导入失败：" + e.getMessage());
            }
        }
    }

    private String displayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Exception ignored) {
        }
        return "文件";
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
