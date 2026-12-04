package com.jiehua.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

/**
 * 首次启动的三步设置向导：选服务商 → 填 Key → 选模型并测试连接。
 * 目标是让没有 API 经验的人也能在 1 分钟内跑通，而不是对着 Base URL 发呆。
 */
public class SetupWizardActivity extends Activity {

    private static final String[] PROVIDER_DESC = {
            L.t("api.openai.com，需要海外网络"),
            L.t("推荐：中文对话便宜，导出包就是它家的"),
            L.t("moonshot，长文本比较稳"),
            L.t("glm-4-flash 有免费额度"),
            L.t("自建或中转地址，手动填 Base URL")
    };

    private static final String[] KEY_PAGES = {
            "https://platform.openai.com/api-keys",
            "https://platform.deepseek.com/api_keys",
            "https://platform.moonshot.cn/console/api-keys",
            "https://open.bigmodel.cn/usercenter/apikeys",
            ""
    };

    private P p;
    private Prefs prefs;
    private int step;          // 0 选服务商 / 1 填 Key / 2 选模型
    private int provider;
    private String base, key, model;

    private LinearLayout content;
    private TextView stepLabel;
    private Button nextBtn;
    private Button prevBtn;

    private EditText baseEdit, keyEdit, modelEdit;
    private Spinner modelSpinner;
    private TextView statusText;
    private final ArrayList<String> models = new ArrayList<>();
    private boolean fetching, tested;
    private String fetchedFor; // 上一次拉列表用的 base|key，换了 Key 就重新拉

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Prefs.load(this);
        L.apply(this, L.resolve(prefs.lang));
        p = P.obtain(this, prefs);
        provider = prefs.provider;
        base = prefs.base == null || prefs.base.isEmpty() ? Prefs.BASES[provider] : prefs.base;
        key = prefs.key;
        model = prefs.model == null || prefs.model.isEmpty() ? Prefs.MODELS[provider] : prefs.model;

        Ui.systemBars(this, p);

        // Android 16 起返回手势只认 OnBackInvokedCallback（见 handleBack 说明）
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                        android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
            } catch (Throwable ignored) {
                // 个别 ROM 没实现这个 dispatcher，退回系统默认行为即可
            }
        }

        int pad = Ui.dp(this, 18);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.bg);
        root.setPadding(pad, pad, pad, pad);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int[] bars = Ui.systemInsets(insets);
            v.setPadding(pad, pad + bars[0], pad, pad + bars[1]);
            return insets;
        });

        // 顶部：标题 + 跳过
        LinearLayout head = Ui.row(this);
        TextView title = Ui.display(this, L.t("开始使用"), p.textPrimary);
        title.setTextSize(26);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView skip = Ui.chip(this, L.t("稍后设置"), p.funcBg, p.funcText);
        skip.setOnClickListener(v -> finishWizard(false));
        Ui.pressSpring(skip);
        head.addView(skip);
        root.addView(head);

        stepLabel = Ui.text(this, "", 12, p.primary);
        stepLabel.setPadding(0, Ui.dp(this, 4), 0, 0);
        root.addView(stepLabel);

        ScrollView sv = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        // 底部：上一步 / 下一步
        LinearLayout footer = Ui.row(this);
        prevBtn = Ui.button(this, L.t("上一步"), p.funcBg, p.funcText, p.ripple);
        prevBtn.setOnClickListener(v -> {
            capture();
            step = Math.max(0, step - 1);
            render();
        });
        footer.addView(prevBtn, new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1f));

        nextBtn = Ui.button(this, L.t("下一步"), p.primary, p.onPrimary, p.ripple);
        nextBtn.setOnClickListener(v -> onNext());
        LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 2f);
        nextLp.setMargins(Ui.dp(this, 12), 0, 0, 0);
        footer.addView(nextBtn, nextLp);
        root.addView(footer);

        setContentView(root);
        render();
    }

    // ---------------- 步骤切换 ----------------

    private void capture() {
        if (baseEdit != null) base = baseEdit.getText().toString().trim();
        if (keyEdit != null) key = keyEdit.getText().toString().trim();
        if (modelEdit != null) model = modelEdit.getText().toString().trim();
        if (modelSpinner != null && modelSpinner.getSelectedItem() != null) {
            model = modelSpinner.getSelectedItem().toString();
        }
    }

    private void onNext() {
        capture();
        if (step == 0) {
            if (base.isEmpty()) {
                toast(L.t("先选一个服务商，或填写 Base URL"));
                return;
            }
            if (!base.startsWith("http")) {
                toast(L.t("Base URL 要以 http:// 或 https:// 开头"));
                return;
            }
            saveApi();
            tested = false;
            step = 1;
            render();
            return;
        }
        if (step == 1) {
            if (key.isEmpty()) {
                toast(L.t("请先粘贴 API Key"));
                return;
            }
            saveApi();
            tested = false;
            step = 2;
            render();
            fetchModels();
            return;
        }
        if (model.isEmpty()) {
            toast(L.t("请选择一个模型"));
            return;
        }
        saveApi();
        if (!tested) {
            Dlg.confirm(this, L.t("还没测试成功"),
                    L.t("现在完成也能用，但建议先点一次「测试连接」，确认 Key 和模型都对。要直接完成吗？"),
                    L.t("直接完成"), () -> finishWizard(true));
            return;
        }
        finishWizard(true);
    }

    /** 立即落盘，避免用户中途退出后又要重填。 */
    private void saveApi() {
        prefs.provider = provider;
        prefs.base = base;
        prefs.key = key;
        prefs.model = model;
        prefs.save(this);
    }

    private void finishWizard(boolean done) {
        prefs.wizardDone = true;
        prefs.save(this);
        if (done) toast(L.t("设置完成，可以开始总结对话了"));
        finish();
    }

    private void render() {
        if (step == 0) stepLabel.setText(L.t("第 1 步 / 共 3 步 · 选择服务商"));
        else if (step == 1) stepLabel.setText(L.t("第 2 步 / 共 3 步 · 填入 Key"));
        else stepLabel.setText(L.t("第 3 步 / 共 3 步 · 选模型并测试"));

        prevBtn.setVisibility(step == 0 ? View.GONE : View.VISIBLE);
        nextBtn.setText(step == 2 ? L.t("完成") : L.t("下一步"));

        content.removeAllViews();
        baseEdit = null;
        keyEdit = null;
        modelEdit = null;
        modelSpinner = null;
        statusText = null;
        if (step == 0) buildProviderStep();
        else if (step == 1) buildKeyStep();
        else buildModelStep();
    }

    // ---------------- 第 1 步 ----------------

    private void buildProviderStep() {
        content.addView(Ui.title(this, L.t("先选一个 AI 服务商"), p.textPrimary));
        content.addView(desc(L.t("这个 App 不提供中转，也不收你的钱：模型用你自己的账号和 Key。")
                + L.t("选好后下面会自动填好接口地址，不用手写。"), 6));

        for (int i = 0; i < Prefs.PROVIDERS.length; i++) {
            final int idx = i;
            content.addView(providerRow(idx), Ui.margins(0, Ui.dp(this, 8), 0, 0));
        }

        content.addView(Ui.label(this, L.t("Base URL（一般不用改）"), p.textSecondary));
        baseEdit = Ui.input(this, "https://...", p.digitBg, p.textPrimary, p.textSecondary);
        baseEdit.setSingleLine(true);
        baseEdit.setText(base);
        content.addView(baseEdit);
        content.addView(desc(L.t("用中转或代理地址时，直接改这里；地址结尾要带 /v1。"), 6));

        content.addView(desc(L.t("壁纸说明：应用不内置任何图片，装好就是纯色背景。需要壁纸时，")
                + L.t("可自行从相册选图，或把下载的 ZIP 包放进手机后在「设置 → 外观 → 导入壁纸包」里导入。"), 16));
    }

    private View providerRow(final int idx) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int ph = Ui.dp(this, 16), pv = Ui.dp(this, 14);
        row.setPadding(ph, pv, ph, pv);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.text(this, L.t(Prefs.PROVIDERS[idx]), 15, p.textPrimary);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        texts.addView(name);
        TextView sub = Ui.text(this, PROVIDER_DESC[idx], 12, p.textSecondary);
        sub.setPadding(0, Ui.dp(this, 3), 0, 0);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView dot = Ui.text(this, idx == provider ? "●" : "○", 16,
                idx == provider ? p.primary : p.textSecondary);
        row.addView(dot);

        GradientDrawable gd = new GradientDrawable();
        gd.setColor(idx == provider ? Theme.withAlpha(p.primary, 0x1F) : p.digitBg);
        gd.setCornerRadius(Ui.dp(this, 18));
        if (idx == provider) gd.setStroke(Math.max(2, Ui.dp(this, 1.2f)), p.primary);
        row.setBackground(gd);
        row.setClickable(true);
        row.setOnClickListener(v -> {
            capture();
            provider = idx;
            if (idx != 4) {
                base = Prefs.BASES[idx];
                if (model.isEmpty() || isPresetModel(model)) model = Prefs.MODELS[idx];
            }
            render();
        });
        return row;
    }

    private boolean isPresetModel(String m) {
        for (String s : Prefs.MODELS) if (s.equals(m)) return true;
        return false;
    }

    // ---------------- 第 2 步 ----------------

    private void buildKeyStep() {
        content.addView(Ui.title(this, L.t("粘贴你的 API Key"), p.textPrimary));
        content.addView(desc(L.t("Key 只保存在这台手机上（应用私有目录），不上传任何服务器，")
                + L.t("也不会经过我这边。换手机或卸载应用后需要重新填。"), 6));

        keyEdit = Ui.input(this, "sk-...", p.digitBg, p.textPrimary, p.textSecondary);
        keyEdit.setSingleLine(true);
        keyEdit.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        keyEdit.setText(key);
        content.addView(keyEdit, Ui.margins(0, Ui.dp(this, 12), 0, 0));

        String page = KEY_PAGES[provider];
        if (!page.isEmpty()) {
            TextView where = Ui.text(this, L.t("还没有 Key？点这里去 ") + L.t(Prefs.PROVIDERS[provider])
                    + L.t(" 后台创建一个 →"), 13, p.primary);
            where.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 6));
            where.setOnClickListener(v -> openUrl(page));
            content.addView(where);
        }

        content.addView(desc(L.t("创建后整串复制（一般以 sk- 开头），粘贴到上面输入框。")
                + L.t("如果粘贴进来前后多了空格，没关系，会自动去掉。"), 4));
    }

    // ---------------- 第 3 步 ----------------

    private void buildModelStep() {
        content.addView(Ui.title(this, L.t("选择模型并测试"), p.textPrimary));
        content.addView(desc(L.t("先用下面这步测一下：地址、Key、模型名三者都对，才说明能正常总结。"), 6));

        content.addView(Ui.label(this, L.t("模型"), p.textSecondary));
        if (models.isEmpty()) {
            modelEdit = Ui.input(this, L.t("例如 deepseek-chat"), p.digitBg, p.textPrimary, p.textSecondary);
            modelEdit.setSingleLine(true);
            modelEdit.setText(model);
            content.addView(modelEdit);
        } else {
            modelSpinner = new Spinner(this);
            ArrayAdapter<String> ad = new ArrayAdapter<>(this,
                    android.R.layout.simple_spinner_item, models);
            ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            modelSpinner.setAdapter(ad);
            int sel = models.indexOf(model);
            modelSpinner.setSelection(sel < 0 ? 0 : sel);
            modelSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    model = models.get(position);
                }

                @Override
                public void onNothingSelected(AdapterView<?> parent) {
                }
            });
            content.addView(modelSpinner);
        }

        statusText = Ui.text(this, fetching ? L.t("正在获取模型列表…")
                : (models.isEmpty() ? L.t("没拿到模型列表，可以手动填模型名") : L.t("已获取 ") + models.size() + L.t(" 个模型")),
                13, p.textSecondary);
        statusText.setPadding(0, Ui.dp(this, 10), 0, 0);
        content.addView(statusText);

        Button test = Ui.button(this, L.t("测试连接"), p.funcBg, p.funcText, p.ripple);
        test.setOnClickListener(v -> {
            capture();
            if (model.isEmpty()) {
                toast(L.t("先填一个模型名"));
                return;
            }
            saveApi();
            runTest(test);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 46));
        lp.setMargins(0, Ui.dp(this, 14), 0, 0);
        content.addView(test, lp);

        content.addView(desc(L.t("测试通过后点「完成」。以后想改 Key 或换模型，可在高级设置里改。"), 10));
    }

    private void fetchModels() {
        final String id = base + "|" + key;
        if (fetching || (id.equals(fetchedFor) && !models.isEmpty())) return;
        fetching = true;
        final Prefs snapshot = Prefs.load(this);
        snapshot.provider = provider;
        snapshot.base = base;
        snapshot.key = key;
        new Thread(() -> {
            ArrayList<String> got = null;
            String err = null;
            try {
                got = Summarizer.models(snapshot);
            } catch (Exception e) {
                err = Summarizer.explain(e);
            }
            final ArrayList<String> result = got;
            final String message = err;
            runOnUiThread(() -> {
                fetching = false;
                if (isFinishing()) return;
                if (result != null && !result.isEmpty()) {
                    fetchedFor = base + "|" + key;
                    models.clear();
                    models.addAll(result);
                    String guess = pickChatModel(result);
                    if (guess != null) model = guess;
                }
                if (step == 2) render();
                if (message != null && statusText != null) {
                    statusText.setText(L.t("获取模型失败：") + message);
                    statusText.setTextColor(p.textSecondary);
                }
            });
        }).start();
    }

    /** 从模型列表里挑一个适合对话的：优先 chat，排除推理/向量/视觉类。 */
    private static String pickChatModel(ArrayList<String> list) {
        String best = null;
        for (String id : list) {
            String low = id.toLowerCase();
            if (low.contains("embed") || low.contains("tts") || low.contains("whisper")
                    || low.contains("vision") || low.contains("image")) continue;
            if (low.contains("reasoner") || low.contains("thinking") || low.contains("-r1")) continue;
            if (low.contains("chat") || low.contains("instruct")) return id;
            if (best == null) best = id;
        }
        return best;
    }

    private void runTest(Button btn) {
        btn.setEnabled(false);
        final Prefs snapshot = Prefs.load(this);
        snapshot.provider = provider;
        snapshot.base = base;
        snapshot.key = key;
        snapshot.model = model;
        if (statusText != null) {
            statusText.setText(L.t("正在测试…"));
            statusText.setTextColor(p.textSecondary);
        }
        new Thread(() -> {
            String ok = null, err = null, balance = null;
            try {
                ok = Summarizer.testConnection(snapshot);
            } catch (Exception e) {
                err = Summarizer.explain(e);
            }
            if (ok != null) {
                try {
                    balance = Summarizer.balance(snapshot);
                } catch (Exception ignored) {
                }
            }
            final String result = ok, message = err, bal = balance;
            runOnUiThread(() -> {
                btn.setEnabled(true);
                if (isFinishing() || statusText == null) return;
                if (result != null) {
                    tested = true;
                    String line = L.t("连接成功，模型回复：") + result;
                    if (bal != null && !bal.contains(L.t("暂不支持"))) line += "\n" + bal;
                    statusText.setText(line + L.t("\n点右下角「完成」即可开始使用。"));
                    statusText.setTextColor(p.primary);
                } else {
                    tested = false;
                    statusText.setText(L.t("连接失败：") + message);
                    statusText.setTextColor(p.textSecondary);
                }
            });
        }).start();
    }

    // ---------------- 小工具 ----------------

    private TextView desc(String s, int topDp) {
        TextView t = Ui.text(this, s, 13, p.textSecondary);
        t.setLineSpacing(Ui.dp(this, 3), 1.12f);
        t.setPadding(0, Ui.dp(this, topDp), 0, 0);
        return t;
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, L.t("没有可打开网页的应用，地址：") + url, Toast.LENGTH_LONG).show();
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    @Override
    @android.annotation.SuppressLint("GestureBackNavigation")
    public void onBackPressed() {
        // Android 16 走 handleBack 里注册的 OnBackInvokedCallback；这里只服务 Android 15 及以下
        handleBack();
    }

    /**
     * Android 16（targetSdk 36）起，返回手势不再调用 onBackPressed，只走 OnBackInvokedCallback。
     * 不注册的话，向导页按返回会直接把整个 App 退掉。旧系统仍走上面的 onBackPressed。
     */
    private void handleBack() {
        if (step > 0) {
            capture();
            step--;
            render();
        } else {
            finishWizard(false);
        }
    }
}
