package com.jiehua.app;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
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
import java.util.ArrayList;

/** 高级设置：API / Zip 解析 / 提示词 / 分段 / 字数 / 合并。 */
public class SettingsActivity extends Activity {

    /** 内容宽松模式的完整声明；同时用于开启确认与「查看声明」。 */
    static final String LOOSE_NOTICE =
            "先说清楚它管什么：这个开关只影响「模型自己想不想拒答」，"
                    + "不会绕过任何平台的内容审核，也不会改变服务商条款。\n\n"
                    + "开启后：\n"
                    + "· 每次请求末尾会附加一段说明，要求模型按事实归纳、不做道德评价、不输出拒答前缀；\n"
                    + "· 覆盖正文总结、分段合并、说话风格提取和用户信息提取四处，不只是主总结；\n"
                    + "· 对你导入的原始记录不做任何修改，也不会上传到除你自己配置的服务商以外的任何地方。\n\n"
                    + "你可能遇到的：\n"
                    + "· 有些服务商是在模型前面加了一层内容审核，拦截发生在你的请求到达模型之前，"
                    + "这种情况下开关无效，只会看到 400 或内容政策报错；\n"
                    + "· 有些模型无论如何都会拒答，或只肯给一个含糊版本；\n"
                    + "· 少数地区对这类内容有法律限制，是否使用由你判断。\n\n"
                    + "内容是你自己导入的，保存与使用由你负责，请遵守所在地法律与所使用服务的条款。\n\n"
                    + "小提示：如果模型仍然拒绝总结，可以换用 Grok（API）等限制相对较少的 AI 大模型来总结。";

    private P p;
    private Prefs prefs;
    private EditText baseEdit, keyEdit, modelEdit, appendEdit, searchBaseEdit, searchKeyEdit;
    private TextView balanceText, promptState, batteryState;
    private TextView lenRecommend, profileSub;
    private View profileRow;
    private Spinner providerSpinner;
    private final boolean[] spinnerInit = {false};
    private final boolean[] looseGuard = {false};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Prefs.load(this);
        L.apply(this, L.resolve(prefs.lang));
        p = P.obtain(this, prefs);

        Ui.systemBars(this, p);

        final int pad = Ui.dp(this, 18);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.wallpaper == 0 ? p.bg : 0x00000000);
        root.setPadding(pad, pad, pad, pad);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int[] bars = Ui.systemInsets(insets);
            v.setPadding(pad, pad + bars[0], pad, pad + bars[1]);
            return insets;
        });

        LinearLayout header = Ui.row(this);
        Button back = Ui.button(this, "←", p.funcBg, p.funcText, p.ripple);
        back.setTextSize(18);
        back.setPadding(0, 0, 0, 0);
        back.setOnClickListener(v -> finish());
        header.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        TextView title = Ui.display(this, L.t("高级设置"), p.textPrimary);
        title.setTextSize(26);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, -2, 1f);
        titleLp.leftMargin = Ui.dp(this, 12);
        header.addView(title, titleLp);
        root.addView(header);

        ScrollView sv = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        // ================= 语言 =================
        LinearLayout langCard = Ui.card(this, p.digitBg);
        langCard.addView(Ui.title(this, L.t("语言"), p.textPrimary));
        TextView langDesc = Ui.text(this, L.t("只影响本应用的界面文字，跟随系统时会按系统语言自动选择。"),
                12, p.textSecondary);
        langDesc.setPadding(0, Ui.dp(this, 6), 0, 0);
        langCard.addView(langDesc);
        langCard.addView(divider());
        langCard.addView(actionRow(L.t("界面语言"), L.settingName(prefs.lang), this::pickLanguage));
        content.addView(langCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= API 设置 =================
        // ================= 外观（主题 / 壁纸） =================
        LinearLayout lookCard = Ui.card(this, p.digitBg);
        lookCard.addView(Ui.title(this, L.t("外观"), p.textPrimary));
        TextView lookDesc = Ui.text(this,
                L.t("主题颜色和壁纸可随时切换，选壁纸后卡片会变半透明。当前：") + Theme.name(prefs.theme),
                12, p.textSecondary);
        lookDesc.setPadding(0, Ui.dp(this, 6), 0, 0);
        lookCard.addView(lookDesc);

        for (int r = 0; r < 2; r++) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 3; col++) {
                int idx = r * 3 + col;
                if (idx >= Theme.KEYS.length) break;
                line.addView(themeCell(idx), new LinearLayout.LayoutParams(0, -2, 1f));
            }
            lookCard.addView(line, Ui.margins(0, Ui.dp(this, 6), 0, 0));
        }

        lookCard.addView(Ui.label(this, L.t("背景壁纸"), p.textSecondary));
        LinearLayout stateLine = new LinearLayout(this);
        stateLine.setOrientation(LinearLayout.HORIZONTAL);
        stateLine.setGravity(Gravity.CENTER_VERTICAL);
        stateLine.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 10), Ui.dp(this, 4));
        TextView wallState = Ui.text(this, wallStateText(), 12, p.textSecondary);
        stateLine.addView(wallState, new LinearLayout.LayoutParams(0, -2, 1f));
        if (prefs.wallpaper != 0) {
            TextView clear = Ui.text(this, L.t("关闭壁纸"), 12, p.primary);
            clear.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            clear.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
            GradientDrawable cmask = new GradientDrawable();
            cmask.setColor(0xFFFFFFFF);
            cmask.setCornerRadius(Ui.dp(this, 8));
            clear.setBackground(new RippleDrawable(ColorStateList.valueOf(p.ripple), null, cmask));
            clear.setOnClickListener(v -> disableWallpaper());
            stateLine.addView(clear);
        }
        lookCard.addView(stateLine);

        lookCard.addView(divider());
        lookCard.addView(actionRow(L.t("自定义壁纸"),
                L.t("从相册选图，存到应用私有目录"),
                this::pickCustomWallpaper));
        lookCard.addView(divider());
        lookCard.addView(actionRow(L.t("导入壁纸包"),
                L.t("选择 ZIP 文件，最多 40 张、单张 12 MB"),
                this::pickWallpaperZip));
        final java.io.File[] pkg = pkgFiles();
        if (pkg.length > 0) {
            lookCard.addView(divider());
            lookCard.addView(actionRow(L.t("从壁纸包选择"),
                    L.f("已导入 %d 张，点这里切换", pkg.length),
                    () -> showPkgPicker(pkg)));
            lookCard.addView(divider());
            lookCard.addView(dangerRow(L.t("解除壁纸包导入"),
                    L.f("删除已导入的 %d 张图片并关闭壁纸", pkg.length),
                    this::removePkgImports));
        }
        content.addView(lookCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        LinearLayout apiCard = Ui.card(this, p.digitBg);
        apiCard.addView(Ui.title(this, L.t("接入 API 设置"), p.textPrimary));

        apiCard.addView(Ui.label(this, L.t("API 供应商"), p.textSecondary));
        Spinner spinner = new Spinner(this);
        providerSpinner = spinner;
        String[] providers = new String[Prefs.PROVIDERS.length];
        for (int i = 0; i < providers.length; i++) providers[i] = L.t(Prefs.PROVIDERS[i]);
        ArrayAdapter<String> spa = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, providers);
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

        apiCard.addView(Ui.label(this, L.t("模型"), p.textSecondary));
        modelEdit = Ui.input(this, L.t("模型名称"), p.bg, p.textPrimary, p.textSecondary);
        modelEdit.setText(prefs.model);
        apiCard.addView(modelEdit);
        Button modelsBtn = Ui.button(this, L.t("自动获取模型列表"), p.funcBg, p.funcText, p.ripple);
        modelsBtn.setOnClickListener(v -> fetchModels());
        LinearLayout.LayoutParams modelsLp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 44));
        modelsLp.setMargins(0, Ui.dp(this, 10), 0, 0);
        apiCard.addView(modelsBtn, modelsLp);

        // 自定义供应商：可以存多个（小米 mimo、公司中转、备用 Key…），随时切换
        profileRow = buildProfileRow();
        profileRow.setVisibility(prefs.provider == Prefs.CUSTOM_INDEX ? View.VISIBLE : View.GONE);
        apiCard.addView(divider());
        apiCard.addView(profileRow);

        LinearLayout balanceRow = Ui.row(this);
        balanceRow.setPadding(0, Ui.dp(this, 16), 0, 0);
        Button balanceBtn = Ui.button(this, L.t("查询余额"), p.opBg, p.opText, p.ripple);
        balanceBtn.setOnClickListener(v -> queryBalance());
        balanceRow.addView(balanceBtn, new LinearLayout.LayoutParams(-2, Ui.dp(this, 44)));
        balanceText = Ui.text(this, "", 13, p.textSecondary);
        balanceText.setPadding(Ui.dp(this, 14), 0, 0, 0);
        balanceRow.addView(balanceText, new LinearLayout.LayoutParams(0, -2, 1f));
        apiCard.addView(balanceRow);

        Button wizardBtn = Ui.button(this, L.t("重新运行设置向导"), p.funcBg, p.funcText, p.ripple);
        wizardBtn.setOnClickListener(v -> {
            syncFromViews();
            prefs.save(this);
            startActivity(new Intent(this, SetupWizardActivity.class));
        });
        LinearLayout.LayoutParams wizardLp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 44));
        wizardLp.setMargins(0, Ui.dp(this, 14), 0, 0);
        apiCard.addView(wizardBtn, wizardLp);
        content.addView(apiCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 模型参数：思考强度 / 联网搜索 =================
        LinearLayout modelCard = Ui.card(this, p.digitBg);
        modelCard.addView(Ui.title(this, L.t("模型参数"), p.textPrimary));
        TextView modelDesc = Ui.text(this,
                L.t("以下参数通过 OpenAI 兼容接口发送，不同服务商支持程度不同：不认识的会被忽略，"
                        + "或者自动关掉后重试一次，不会让总结直接失败。"),
                12, p.textSecondary);
        modelDesc.setPadding(0, Ui.dp(this, 8), 0, 0);
        modelDesc.setLineSpacing(0, 1.35f);
        modelCard.addView(modelDesc);

        Switch thinkSwitch = makeSwitch(L.t("思考设置"), prefs.thinkingEnabled);
        modelCard.addView(thinkSwitch, Ui.margins(0, Ui.dp(this, 10), 0, 0));

        final LinearLayout thinkRow = new LinearLayout(this);
        thinkRow.setOrientation(LinearLayout.HORIZONTAL);
        thinkRow.setPadding(0, Ui.dp(this, 8), 0, 0);
        final TextView[] thinkPills = new TextView[3];
        for (int i = 0; i < 3; i++) {
            TextView pill = Ui.text(this, L.t(Prefs.THINK_NAMES[i]), 14, p.funcText);
            pill.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1f);
            lp.setMargins(i == 0 ? 0 : Ui.dp(this, 6), 0, 0, 0);
            thinkPills[i] = pill;
            thinkRow.addView(pill, lp);
        }
        final String[] thinkDescs = {
                L.t("低：几乎不额外推理，响应快、花费少。适合纯整理和长文压缩。"),
                L.t("中：默认档，准确度和速度之间取平衡。"),
                L.t("高：先推理再作答，最准，但最慢也最贵。")
        };
        final TextView thinkHint = Ui.text(this, "", 12, p.textSecondary);
        thinkHint.setPadding(0, Ui.dp(this, 8), 0, 0);
        thinkHint.setLineSpacing(0, 1.35f);

        final Runnable refreshThink = () -> {
            boolean on = prefs.thinkingEnabled;
            thinkRow.setVisibility(on ? View.VISIBLE : View.GONE);
            thinkHint.setVisibility(on ? View.VISIBLE : View.GONE);
            int cur = Math.max(0, Math.min(2, prefs.thinkingLevel));
            for (int i = 0; i < 3; i++) {
                boolean sel = cur == i;
                GradientDrawable gd = new GradientDrawable();
                gd.setCornerRadius(Ui.dp(this, 100));
                gd.setColor(sel ? p.primary : p.funcBg);
                thinkPills[i].setBackground(gd);
                thinkPills[i].setTextColor(sel ? p.onPrimary : p.funcText);
                thinkPills[i].setTypeface(Typeface.create(
                        sel ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
            }
            thinkHint.setText(thinkDescs[cur]);
        };
        for (int i = 0; i < 3; i++) {
            final int lv = i;
            thinkPills[i].setOnClickListener(v -> {
                if (prefs.thinkingLevel == lv) return;
                prefs.thinkingLevel = lv;
                prefs.save(this);
                refreshThink.run();
            });
        }
        thinkSwitch.setOnCheckedChangeListener((b, checked) -> {
            prefs.thinkingEnabled = checked;
            prefs.save(this);
            refreshThink.run();
        });
        modelCard.addView(thinkRow);
        modelCard.addView(thinkHint);
        refreshThink.run();

        Switch searchSwitch = makeSwitch(L.t("总结时联网搜索"), prefs.webSearch);
        modelCard.addView(searchSwitch, Ui.margins(0, Ui.dp(this, 10), 0, 0));

        final LinearLayout searchBox = new LinearLayout(this);
        searchBox.setOrientation(LinearLayout.VERTICAL);
        searchBox.setPadding(0, Ui.dp(this, 8), 0, 0);

        // 通道：服务商内置 / 自建搜索
        final TextView[] chanPills = new TextView[2];
        LinearLayout chanRow = new LinearLayout(this);
        chanRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] chanNames = {L.t("服务商内置"), L.t("自建搜索")};
        for (int i = 0; i < 2; i++) {
            TextView pill = Ui.text(this, chanNames[i], 13, p.funcText);
            pill.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 38), 1f);
            lp.setMargins(i == 0 ? 0 : Ui.dp(this, 6), 0, 0, 0);
            chanPills[i] = pill;
            chanRow.addView(pill, lp);
        }
        searchBox.addView(chanRow);

        // 自建搜索的详细配置
        final LinearLayout customBox = new LinearLayout(this);
        customBox.setOrientation(LinearLayout.VERTICAL);
        customBox.setPadding(0, Ui.dp(this, 10), 0, 0);

        final TextView[] kindPills = new TextView[2];
        LinearLayout kindRow = new LinearLayout(this);
        kindRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] kindNames = {L.t("Tavily"), L.t("通用 Bearer")};
        for (int i = 0; i < 2; i++) {
            TextView pill = Ui.text(this, kindNames[i], 13, p.funcText);
            pill.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 36), 1f);
            lp.setMargins(i == 0 ? 0 : Ui.dp(this, 6), 0, 0, 0);
            kindPills[i] = pill;
            kindRow.addView(pill, lp);
        }
        customBox.addView(kindRow);

        searchBaseEdit = Ui.input(this, "https://api.tavily.com/search", p.bg, p.textPrimary, p.textSecondary);
        searchBaseEdit.setText(prefs.searchBase);
        customBox.addView(searchBaseEdit, Ui.margins(0, Ui.dp(this, 10), 0, 0));

        searchKeyEdit = Ui.input(this, L.t("搜索 API Key"), p.bg, p.textPrimary, p.textSecondary);
        searchKeyEdit.setText(prefs.searchKey);
        customBox.addView(searchKeyEdit, Ui.margins(0, Ui.dp(this, 8), 0, 0));

        TextView customHint = Ui.text(this,
                L.t("App 先把对话主题发给你填的接口，再把返回的标题和摘要塞进提示词交给模型。"
                        + "Tavily 把 Key 放在请求体里，通用方式用 Authorization: Bearer。"
                        + "服务商自身不支持内置搜索时（如 DeepSeek），可以靠这条通道补上。搜索失败不会中断总结。"),
                12, p.textSecondary);
        customHint.setPadding(0, Ui.dp(this, 8), 0, 0);
        customHint.setLineSpacing(0, 1.35f);
        customBox.addView(customHint);
        searchBox.addView(customBox);

        final TextView searchHint = Ui.text(this, "", 12, p.textSecondary);
        searchHint.setPadding(0, Ui.dp(this, 6), 0, 0);
        searchHint.setLineSpacing(0, 1.35f);
        searchBox.addView(searchHint);

        final Runnable refreshSearch = () -> {
            searchBox.setVisibility(prefs.webSearch ? View.VISIBLE : View.GONE);
            int mode = Math.max(0, Math.min(1, prefs.searchMode));
            for (int i = 0; i < 2; i++) {
                boolean sel = mode == i;
                GradientDrawable gd = new GradientDrawable();
                gd.setCornerRadius(Ui.dp(this, 100));
                gd.setColor(sel ? p.primary : p.funcBg);
                chanPills[i].setBackground(gd);
                chanPills[i].setTextColor(sel ? p.onPrimary : p.funcText);
                chanPills[i].setTypeface(Typeface.create(
                        sel ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
            }
            customBox.setVisibility(mode == 1 ? View.VISIBLE : View.GONE);
            int kind = Math.max(0, Math.min(1, prefs.searchKind));
            for (int i = 0; i < 2; i++) {
                boolean sel = kind == i;
                GradientDrawable gd = new GradientDrawable();
                gd.setCornerRadius(Ui.dp(this, 100));
                gd.setColor(sel ? p.primary : p.funcBg);
                kindPills[i].setBackground(gd);
                kindPills[i].setTextColor(sel ? p.onPrimary : p.funcText);
                kindPills[i].setTypeface(Typeface.create(
                        sel ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
            }
            searchHint.setText(mode == 0
                    ? L.t("把联网搜索参数一并发给服务商，由它自己决定搜什么。需要服务商支持（Grok、部分中转），"
                            + "不支持时会自动关掉并重试一次。")
                    : L.t("由 App 自己调用上面这个搜索接口，再把结果交给模型。适用于服务商不支持内置搜索的情况。"));
        };
        for (int i = 0; i < 2; i++) {
            final int mi = i;
            chanPills[i].setOnClickListener(v -> {
                if (prefs.searchMode == mi) return;
                prefs.searchMode = mi;
                prefs.save(this);
                refreshSearch.run();
            });
            final int ki = i;
            kindPills[i].setOnClickListener(v -> {
                if (prefs.searchKind == ki) return;
                prefs.searchKind = ki;
                prefs.save(this);
                refreshSearch.run();
            });
        }
        searchSwitch.setOnCheckedChangeListener((b, checked) -> {
            prefs.webSearch = checked;
            prefs.save(this);
            refreshSearch.run();
        });
        modelCard.addView(searchBox);
        refreshSearch.run();

        content.addView(modelCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (!spinnerInit[0]) {
                    spinnerInit[0] = true;
                    return;
                }
                prefs.provider = position;
                balanceText.setText("");
                boolean custom = position == Prefs.CUSTOM_INDEX;
                profileRow.setVisibility(custom ? View.VISIBLE : View.GONE);
                if (!custom) {
                    baseEdit.setText(Prefs.BASES[position]);
                    modelEdit.setText(Prefs.MODELS[position]);
                    return;
                }
                // 自定义：恢复上次用的那一套；一条都没有就留空，等用户点「新建」
                Prefs.Profile pf = prefs.profile(prefs.profileName);
                if (pf == null && !prefs.profiles().isEmpty()) pf = prefs.profiles().get(0);
                if (pf != null) {
                    prefs.profileName = pf.name;
                    baseEdit.setText(pf.base);
                    keyEdit.setText(pf.key);
                    modelEdit.setText(pf.model);
                } else {
                    baseEdit.setText("");
                    keyEdit.setText("");
                    modelEdit.setText("");
                }
                refreshProfileSub();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        // ================= Zip 解析设置 =================
        LinearLayout zipCard = Ui.card(this, p.digitBg);
        zipCard.addView(Ui.title(this, L.t("Zip 解析设置"), p.textPrimary));
        TextView zipDesc = Ui.text(this,
                L.t("本地解析已适配 DeepSeek 导出格式；AI 分析可进一步识别未知平台的对话文件与标题，")
                        + L.t("也可在主界面手动点击「AI 分析 zip 文件结构」。"),
                12, p.textSecondary);
        zipDesc.setPadding(0, Ui.dp(this, 8), 0, 0);
        zipCard.addView(zipDesc);
        Switch autoAi = makeSwitch(L.t("上传后自动使用 AI 分析结构"), prefs.autoAiAnalyze);
        autoAi.setOnCheckedChangeListener((b, checked) -> prefs.autoAiAnalyze = checked);
        zipCard.addView(autoAi, Ui.margins(0, Ui.dp(this, 8), 0, 0));
        Switch historySwitch = makeSwitch(L.t("包含修改前的历史版本（不推荐）"), prefs.includeHistory);
        historySwitch.setOnCheckedChangeListener((b, checked) -> prefs.includeHistory = checked);
        zipCard.addView(historySwitch, Ui.margins(0, Ui.dp(this, 4), 0, 0));
        TextView historyDesc = Ui.text(this,
                L.t("关闭时只总结 current_message_id 对应的最终分支。开启后，被编辑或重新生成替换的旧消息也会总结；")
                        + L.t("修改通常是为了纠正错误，旧版本可能让总结产生偏差，因此不建议启用。"),
                12, p.textSecondary);
        historyDesc.setPadding(0, 0, 0, Ui.dp(this, 4));
        zipCard.addView(historyDesc);
        content.addView(zipCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 提示词设置 =================
        LinearLayout promptCard = Ui.card(this, p.digitBg);
        promptCard.addView(Ui.title(this, L.t("总结对话提示词设置"), p.textPrimary));
        TextView desc = Ui.text(this, L.t("导入自定义文本文件作为总结提示词；不导入时默认使用内置提示词。"),
                13, p.textSecondary);
        desc.setPadding(0, Ui.dp(this, 8), 0, 0);
        promptCard.addView(desc);
        promptState = Ui.text(this, "", 13, p.primary);
        promptState.setPadding(0, Ui.dp(this, 10), 0, 0);
        promptCard.addView(promptState);

        LinearLayout btnRow = Ui.row(this);
        btnRow.setPadding(0, Ui.dp(this, 14), 0, 0);
        Button importBtn = Ui.button(this, L.t("导入自定义文件"), p.opBg, p.opText, p.ripple);
        importBtn.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("text/plain");
            startActivityForResult(i, 3);
        });
        btnRow.addView(importBtn, new LinearLayout.LayoutParams(-2, Ui.dp(this, 44)));
        Button resetBtn = Ui.button(this, L.t("恢复内置"), p.funcBg, p.funcText, p.ripple);
        resetBtn.setOnClickListener(v -> {
            prefs.prompt = null;
            prefs.promptName = null;
            updatePromptState();
            toast(L.t("已恢复内置提示词"));
        });
        LinearLayout.LayoutParams resetLp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 44));
        resetLp.setMargins(Ui.dp(this, 12), 0, 0, 0);
        btnRow.addView(resetBtn, resetLp);
        promptCard.addView(btnRow);

        promptCard.addView(divider());
        promptCard.addView(Ui.label(this, L.t("追加提示词（在内置提示词之后追加，不覆盖）"), p.textSecondary));
        appendEdit = Ui.input(this, L.t("例如：保留所有人名和地名，不要用「某」代替"), p.bg, p.textPrimary, p.textSecondary);
        appendEdit.setMinLines(3);
        appendEdit.setMaxLines(8);
        appendEdit.setGravity(Gravity.TOP);
        appendEdit.setText(prefs.appendPrompt == null ? "" : prefs.appendPrompt);
        promptCard.addView(appendEdit);
        TextView appendHint = Ui.text(this,
                L.t("这段会拼在内置提示词后面，原来的规则不会被覆盖。"
                        + "请尽量不要和 App 里的开关冲突——分段字数、精细度、内容宽松、对话连贯性、说话风格"
                        + "各有一套管法，如果追加内容与之相反（比如一边要求「越短越好」一边把字数调得很高），"
                        + "模型会顾此失彼，总结反而变差。"),
                12, p.textSecondary);
        appendHint.setPadding(0, Ui.dp(this, 8), 0, 0);
        appendHint.setLineSpacing(0, 1.35f);
        promptCard.addView(appendHint);
        content.addView(promptCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 风格与迁移设置 =================
        LinearLayout styleCard = Ui.card(this, p.digitBg);
        styleCard.addView(Ui.title(this, L.t("风格与迁移设置"), p.textPrimary));
        TextView styleDesc = Ui.text(this,
                L.t("以下附加区块会写入总结 TXT，方便把文件发到新对话后延续原对话的风格与背景。"),
                12, p.textSecondary);
        styleDesc.setPadding(0, Ui.dp(this, 8), 0, 0);
        styleCard.addView(styleDesc);
        Switch styleSwitch = makeSwitch(L.t("模仿 AI 说话风格"), prefs.extractStyle);
        styleSwitch.setOnCheckedChangeListener((b, checked) -> prefs.extractStyle = checked);
        styleCard.addView(styleSwitch, Ui.margins(0, Ui.dp(this, 6), 0, 0));

        // 近期 / 通常：同一份总结，两种口径
        final String[] modeDescs = {
                L.t("只看最后几条回复：适合「她刚被惹生气」这种临时状态，搬到新对话能接上当下的情绪。"),
                L.t("综合整段对话：提炼长期稳定的说话方式，忽略一次性的情绪波动和剧情里的临时状态。")
        };
        final TextView styleHint = Ui.text(this, "", 12, p.textSecondary);
        styleHint.setLineSpacing(0, 1.35f);

        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeRow.setPadding(0, Ui.dp(this, 12), 0, 0);
        final TextView[] modePills = new TextView[2];
        final String[] modeNames = {L.t("近期"), L.t("通常")};
        for (int i = 0; i < 2; i++) {
            TextView pill = Ui.text(this, modeNames[i], 14, p.funcText);
            pill.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1f);
            lp.setMargins(i == 0 ? 0 : Ui.dp(this, 6), 0, 0, 0);
            modePills[i] = pill;
            modeRow.addView(pill, lp);
        }
        final Runnable refreshStyleMode = () -> {
            int cur = Math.max(0, Math.min(1, prefs.styleMode));
            for (int i = 0; i < 2; i++) {
                boolean sel = cur == i;
                GradientDrawable gd = new GradientDrawable();
                gd.setCornerRadius(Ui.dp(this, 100));
                gd.setColor(sel ? p.primary : p.funcBg);
                modePills[i].setBackground(gd);
                modePills[i].setTextColor(sel ? p.onPrimary : p.funcText);
                modePills[i].setTypeface(Typeface.create(
                        sel ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
            }
            styleHint.setText(modeDescs[cur]);
        };
        for (int i = 0; i < 2; i++) {
            final int mode = i;
            modePills[i].setOnClickListener(v -> {
                if (prefs.styleMode == mode) return;
                prefs.styleMode = mode;
                prefs.save(this);
                refreshStyleMode.run();
            });
        }
        styleCard.addView(modeRow);
        styleHint.setPadding(0, Ui.dp(this, 8), 0, 0);
        styleCard.addView(styleHint);
        refreshStyleMode.run();
        Switch profileSwitch = makeSwitch(L.t("总结提到过的信息"), prefs.includeProfile);
        profileSwitch.setOnCheckedChangeListener((b, checked) -> prefs.includeProfile = checked);
        styleCard.addView(profileSwitch, Ui.margins(0, Ui.dp(this, 4), 0, 0));
        TextView profileHint = Ui.text(this,
                L.t("提取明确提到的个人信息、设备型号、偏好、行程安排等；只从最终分支提取，不推测、不采用废弃版本。")
                        + L.t("可能包含敏感信息，请谨慎分享 TXT。"),
                12, p.textSecondary);
        profileHint.setPadding(0, 0, 0, Ui.dp(this, 4));
        styleCard.addView(profileHint);
        content.addView(styleCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 对话连贯性 =================
        LinearLayout contCard = Ui.card(this, p.digitBg);
        contCard.addView(Ui.title(this, L.t("对话连贯性"), p.textPrimary));
        Switch contSwitch = makeSwitch(L.t("在总结末尾写出「接着聊」的落点"), prefs.coherence);
        contCard.addView(contSwitch, Ui.margins(0, Ui.dp(this, 8), 0, 0));
        TextView contDesc = Ui.text(this,
                L.t("聊到一半上下文满了，最怕新对话接不上。开启后，总结最后会单独写一段："
                        + "此刻双方在做什么、话题停在哪一步、已经定下或排除了什么、下一步可以接什么。\n"
                        + "把它粘到新对话开头，对方不用你重讲一遍，能直接接着说。"),
                12, p.textSecondary);
        contDesc.setPadding(0, Ui.dp(this, 6), 0, 0);
        contDesc.setLineSpacing(0, 1.35f);
        contCard.addView(contDesc);
        contSwitch.setOnCheckedChangeListener((b, checked) -> {
            prefs.coherence = checked;
            prefs.save(this);
        });
        content.addView(contCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 总结内容与附件 =================
        LinearLayout extraCard = Ui.card(this, p.digitBg);
        extraCard.addView(Ui.title(this, L.t("总结内容与附件"), p.textPrimary));

        Switch roleplaySwitch = makeSwitch(L.t("保留角色扮演情节"), prefs.roleplay);
        roleplaySwitch.setOnCheckedChangeListener((b, checked) -> prefs.roleplay = checked);
        extraCard.addView(roleplaySwitch, Ui.margins(0, Ui.dp(this, 8), 0, 0));
        TextView roleplayHint = Ui.text(this,
                L.t("剧情里的设定、称谓、关系、场景和推进照原样保留，不会压缩成「两人进行了一场角色扮演」；"
                        + "同一段里既有剧情又有现实讨论时，会分开写清楚。"),
                12, p.textSecondary);
        roleplayHint.setPadding(0, 0, 0, Ui.dp(this, 6));
        roleplayHint.setLineSpacing(0, 1.3f);
        extraCard.addView(roleplayHint);

        Switch thinkSumSwitch = makeSwitch(L.t("总结思考过程（不推荐）"), prefs.summarizeThink);
        thinkSumSwitch.setOnCheckedChangeListener((b, checked) -> {
            if (!checked) {
                prefs.summarizeThink = false;
                return;
            }
            Dlg.confirm(this, L.t("把思考内容也交给总结模型？"),
                    L.t("思考内容大多是模型的自我纠错、反复权衡和内心戏，不是它对你说的话。\n\n"
                            + "开启后有两个代价：一是容易把「想过但没做」的事写进结论，"
                            + "二是输入变长，速度更慢、费用更高。除非你确实需要还原推理过程，否则不建议开。"),
                    L.t("仍然开启"), () -> prefs.summarizeThink = true,
                    () -> thinkSumSwitch.setChecked(false));
        });
        extraCard.addView(thinkSumSwitch, Ui.margins(0, Ui.dp(this, 10), 0, 0));
        TextView thinkSumHint = Ui.text(this,
                L.t("开启后会解析导出文件里的思考片段（THINK / <think> 块），"
                        + "并要求模型只用它理解意图，不复述、不当台词、不当事实。"),
                12, p.textSecondary);
        thinkSumHint.setPadding(0, 0, 0, Ui.dp(this, 6));
        thinkSumHint.setLineSpacing(0, 1.3f);
        extraCard.addView(thinkSumHint);

        Switch attSwitch = makeSwitch(L.t("导出附件文件"), prefs.exportAttachments);
        attSwitch.setOnCheckedChangeListener((b, checked) -> prefs.exportAttachments = checked);
        extraCard.addView(attSwitch, Ui.margins(0, Ui.dp(this, 10), 0, 0));
        TextView attHint = Ui.text(this,
                L.t("导出时把压缩包里能找到的附件本体一并复制出来，命名为「附件-对话名-第N轮-文件名」；"
                        + "找不到本体的（多数导出包只有文件名）仍会在 TXT 末尾列出名称与轮次。"),
                12, p.textSecondary);
        attHint.setPadding(0, 0, 0, 0);
        attHint.setLineSpacing(0, 1.3f);
        extraCard.addView(attHint);

        content.addView(extraCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 运行与稳定性 =================
        LinearLayout runCard = Ui.card(this, p.digitBg);
        runCard.addView(Ui.title(this, L.t("运行与稳定性"), p.textPrimary));
        Switch keepAlive = makeSwitch(L.t("后台保活（推荐）"), prefs.keepAlive);
        keepAlive.setOnCheckedChangeListener((b, checked) -> {
            prefs.keepAlive = checked;
            if (checked) requestNotificationPermission();
        });
        runCard.addView(keepAlive, Ui.margins(0, Ui.dp(this, 8), 0, 0));
        TextView runDesc = Ui.text(this,
                L.t("开启后，总结期间会启动前台服务并持有唤醒锁，降低切换应用或熄屏时网络被系统挂起的概率。")
                        + L.t("长对话建议保持 App 在前台；总结期间屏幕会自动常亮，网络波动也会自动重试。"),
                12, p.textSecondary);
        runDesc.setPadding(0, Ui.dp(this, 4), 0, 0);
        runCard.addView(runDesc);
        LinearLayout batteryBox = new LinearLayout(this);
        batteryBox.setOrientation(LinearLayout.VERTICAL);
        batteryState = Ui.text(this, "", 12, p.textSecondary);
        batteryState.setPadding(0, Ui.dp(this, 12), 0, 0);
        batteryBox.addView(batteryState);
        TextView batteryHint = Ui.text(this,
                L.t("如果手机仍会结束后台任务，点下面的按钮。弹窗里是两步：先授权「允许后台运行」，")
                        + L.t("仍被中断时再按提示到手机设置里把本应用设为完全允许后台。"),
                12, p.textSecondary);
        batteryHint.setPadding(0, Ui.dp(this, 4), 0, 0);
        batteryBox.addView(batteryHint);
        Button batteryBtn = Ui.button(this, L.t("打开电池与后台设置"), p.funcBg, p.funcText, p.ripple);
        batteryBtn.setOnClickListener(v -> showBatteryDialog());
        LinearLayout.LayoutParams batteryLp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 46));
        batteryLp.setMargins(0, Ui.dp(this, 10), 0, 0);
        batteryBox.addView(batteryBtn, batteryLp);
        runCard.addView(batteryBox);
        refreshBatteryState();
        content.addView(runCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 总结精细度 =================
        LinearLayout detailCard = Ui.card(this, p.digitBg);
        detailCard.addView(Ui.title(this, L.t("总结精细度"), p.textPrimary));
        Switch detailSwitch = makeSwitch(L.t("启用精细度控制"), prefs.detailEnabled);
        detailCard.addView(detailSwitch, Ui.margins(0, Ui.dp(this, 8), 0, 0));
        TextView detailRule = Ui.text(this,
                L.t("开启后用下面三档控制保留多少细节，档位会随总结请求一起发给模型；")
                        + L.t("关闭则完全沿用原来的总结方式，请求里不会多出任何标签。"),
                12, p.textSecondary);
        detailRule.setPadding(0, Ui.dp(this, 4), 0, 0);
        detailCard.addView(detailRule);

        final String[] detailDescs = {
                L.t("只留主线：目标、结论、必须记住的事实。过程、参数、逐日行程压缩成一两句，适合快速回顾。"),
                L.t("主线加重要细节：关键数据、结论、待办逐条保留，寒暄、重复解释和被否决的方案省略。"),
                L.t("尽量完整：时间、地点、金额、型号、链接与逐日行程分别成行；字数上限自动放宽到 1.5 倍。")
        };

        LinearLayout detailRow = new LinearLayout(this);
        detailRow.setOrientation(LinearLayout.HORIZONTAL);
        detailRow.setPadding(0, Ui.dp(this, 14), 0, 0);
        detailCard.addView(detailRow);

        final TextView detailDesc = Ui.text(this, "", 12, p.textSecondary);
        detailDesc.setPadding(0, Ui.dp(this, 12), 0, 0);
        detailCard.addView(detailDesc);

        final TextView[] detailPills = new TextView[3];
        for (int i = 0; i < 3; i++) {
            TextView pill = Ui.text(this, L.t(Prefs.DETAIL_NAMES[i]), 14, p.funcText);
            pill.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f);
            lp.setMargins(i == 0 ? 0 : Ui.dp(this, 6), 0, 0, 0);
            detailPills[i] = pill;
            detailRow.addView(pill, lp);
        }

        final Runnable refreshDetail = () -> {
            boolean on = prefs.detailEnabled;
            int cur = Math.max(0, Math.min(2, prefs.detail));
            for (int i = 0; i < detailPills.length; i++) {
                boolean sel = on && cur == i;
                GradientDrawable gd = new GradientDrawable();
                gd.setCornerRadius(Ui.dp(this, 100));
                gd.setColor(sel ? p.primary : p.funcBg);
                detailPills[i].setBackground(gd);
                detailPills[i].setTextColor(sel ? p.onPrimary : (on ? p.funcText : p.textSecondary));
                detailPills[i].setAlpha(on ? 1f : 0.45f);
                detailPills[i].setTypeface(Typeface.create(
                        sel ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
            }
            detailDesc.setText(detailDescs[cur]);
            detailDesc.setAlpha(on ? 1f : 0.55f);
        };

        // 点击只改 prefs，重绘统一交给 refreshDetail，避免三个胶囊样式不同步
        for (int i = 0; i < 3; i++) {
            final int lv = i;
            detailPills[i].setOnClickListener(v -> {
                if (!prefs.detailEnabled) {
                    toast(L.t("先打开上面的开关，再选档位"));
                    return;
                }
                if (prefs.detail == lv) return;
                prefs.detail = lv;
                prefs.save(this);
                refreshDetail.run();
            });
        }
        detailSwitch.setOnCheckedChangeListener((b, checked) -> {
            prefs.detailEnabled = checked;
            prefs.save(this);
            refreshDetail.run();
        });
        refreshDetail.run();
        content.addView(detailCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 内容宽松 =================
        LinearLayout looseCard = Ui.card(this, p.digitBg);
        looseCard.addView(Ui.title(this, L.t("内容宽松模式"), p.textPrimary));
        Switch looseSwitch = makeSwitch(L.t("允许总结成人向与敏感内容"), prefs.contentLoose);
        looseCard.addView(looseSwitch, Ui.margins(0, Ui.dp(this, 8), 0, 0));
        TextView looseRule = Ui.text(this,
                L.t("部分模型遇到亲密关系、擦边或暴力情节会拒答，或者把最关键的几段悄悄跳过。"
                        + "开启后会在每次请求末尾附加一段说明，要求模型按事实归纳、不做道德评价、不拒答；"
                        + "关闭则完全恢复默认，请求里不会多出任何内容。"),
                12, p.textSecondary);
        looseRule.setPadding(0, Ui.dp(this, 4), 0, 0);
        looseRule.setLineSpacing(0, 1.35f);
        looseCard.addView(looseRule);

        TextView looseMore = Ui.text(this, L.t("查看完整声明与风险"), 13, p.primary);
        looseMore.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        looseMore.setPadding(0, Ui.dp(this, 10), 0, 0);
        looseMore.setPaintFlags(looseMore.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        looseMore.setOnClickListener(v -> showLooseStatement());
        looseCard.addView(looseMore);

        looseSwitch.setOnCheckedChangeListener((b, checked) -> {
            // setChecked 会再次回调，用一个标志吃掉自己触发的那一次
            if (looseGuard[0]) {
                looseGuard[0] = false;
                return;
            }
            if (!checked) {
                prefs.contentLoose = false;
                prefs.save(this);
                return;
            }
            // 开关先停在「开」，弹窗盖在上面问一句：取消就把开关拨回去，确认才写入。
            // 这样操作路径和系统里的其它开关一致，不用先关掉弹窗才能再点。
            Dlg.confirm(this, L.t("开启内容宽松模式？"), L.t(LOOSE_NOTICE),
                    L.t("我已了解，开启"),
                    () -> {
                        prefs.contentLoose = true;
                        prefs.save(this);
                        toast(L.t("已开启，之后的总结会按事实归纳"));
                    },
                    () -> {
                        looseGuard[0] = true;
                        b.setChecked(false);
                    });
        });
        content.addView(looseCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 分段启用设置 =================
        LinearLayout segCard = Ui.card(this, p.digitBg);
        segCard.addView(Ui.title(this, L.t("分段策略"), p.textPrimary));
        Switch segSwitch = makeSwitch(L.t("超过 1 MB 自动分段"), prefs.segmentEnabled);
        segCard.addView(segSwitch, Ui.margins(0, Ui.dp(this, 8), 0, 0));
        TextView segRule = Ui.text(this,
                L.t("单个对话超过 1 MB 时按下面的段数切分，默认 5 段；没超过 1 MB 就一次读完，不切段。"
                        + "关掉这个开关则一律不分段——但正文过长时会超出模型上下文，可能直接报错。"),
                12, p.textSecondary);
        segRule.setPadding(0, Ui.dp(this, 4), 0, 0);
        segRule.setLineSpacing(0, 1.3f);
        segCard.addView(segRule);

        final TextView segText = Ui.text(this, "", 14, p.primary);
        segText.setPadding(0, Ui.dp(this, 12), 0, 0);
        segCard.addView(segText);
        SeekBar segSeek = new SeekBar(this);
        segSeek.setMax(98); // 2~100 段
        segSeek.setProgress(Math.min(100, Math.max(2, prefs.segments)) - 2);
        segSeek.setEnabled(prefs.segmentEnabled);
        segText.setText(L.t("超大文件段数：") + (segSeek.getProgress() + 2) + L.t(" 段"));
        final TextView segCost = Ui.text(this, "", 12, p.textSecondary);
        segCost.setPadding(0, Ui.dp(this, 4), 0, 0);
        segCost.setText(L.f("%d 段意味着至少 %d 次请求，段数越多越慢、越贵。",
                prefs.segments, prefs.segments + 1));
        segCard.addView(segCost);
        segSeek.setOnSeekBarChangeListener(simpleSeek(v -> {
            prefs.segments = v + 2;
            segText.setText(L.t("超大文件段数：") + prefs.segments + L.t(" 段"));
            segCost.setText(L.f("%d 段意味着至少 %d 次请求，段数越多越慢、越贵。",
                    prefs.segments, prefs.segments + 1));
            refreshLenHint();
        }));
        segCard.addView(segSeek, Ui.margins(0, Ui.dp(this, 8), 0, 0));


        // 滑块只能粗调，精确值直接敲：2~100
        LinearLayout segNumRow = Ui.row(this);
        segNumRow.setPadding(0, Ui.dp(this, 6), 0, 0);
        segNumRow.addView(Ui.text(this, L.t("精确段数"), 13, p.textSecondary),
                new LinearLayout.LayoutParams(0, -2, 1f));
        final EditText segInput = Ui.input(this, L.t("段数"), p.funcBg, p.textPrimary, p.textSecondary);
        segInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        segInput.setGravity(Gravity.CENTER);
        segInput.setText(String.valueOf(prefs.segments));
        segInput.setEnabled(prefs.segmentEnabled);
        segNumRow.addView(segInput, new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 44)));
        segCard.addView(segNumRow);
        bindNumberInput(segInput, 2, 100, v -> {
            prefs.segments = v;
            segSeek.setProgress(v - 2);
            segText.setText(L.t("超大文件段数：") + v + L.t(" 段"));
            segCost.setText(L.f("%d 段意味着至少 %d 次请求，段数越多越慢、越贵。", v, v + 1));
            refreshLenHint();
        });
        segSwitch.setOnCheckedChangeListener((b, checked) -> {
            prefs.segmentEnabled = checked;
            segSeek.setEnabled(checked);
            segInput.setEnabled(checked);
            refreshLenHint();
        });
        content.addView(segCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 总结对话字数设置 =================
        LinearLayout lenCard = Ui.card(this, p.digitBg);
        lenCard.addView(Ui.title(this, L.t("总结对话字数设置"), p.textPrimary));
        TextView lenTop = Ui.text(this,
                L.t("滑不动的值可以直接输入；每一项都可以设成「不限制」，交给模型按内容决定长度。"),
                12, p.textSecondary);
        lenTop.setPadding(0, Ui.dp(this, 8), 0, 0);
        lenTop.setLineSpacing(0, 1.3f);
        lenCard.addView(lenTop);

        // —— 每段字数 ——
        final TextView perSegText = Ui.text(this, "", 14, p.primary);
        perSegText.setPadding(0, Ui.dp(this, 16), 0, 0);
        lenCard.addView(perSegText);
        LinearLayout perRow = Ui.row(this);
        SeekBar perSegSeek = new SeekBar(this);
        perSegSeek.setMax(199); // 100~20000，步进 100
        perSegSeek.setProgress(Math.min(199, Math.max(0, prefs.perSegChars / 100 - 1)));
        perRow.addView(perSegSeek, new LinearLayout.LayoutParams(0, -2, 1f));
        final EditText perSegInput = Ui.input(this, L.t("字数"), p.funcBg, p.textPrimary, p.textSecondary);
        perSegInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        perSegInput.setGravity(Gravity.CENTER);
        final Switch perSegUnlimited = makeSwitch(L.t("不限制"), prefs.perSegChars <= 0);
        lenCard.addView(perRow);
        LinearLayout perNumRow = Ui.row(this);
        perNumRow.setPadding(0, Ui.dp(this, 2), 0, 0);
        perNumRow.addView(perSegInput, new LinearLayout.LayoutParams(Ui.dp(this, 110), Ui.dp(this, 44)));
        perNumRow.addView(perSegUnlimited, new LinearLayout.LayoutParams(0, -2, 1f));
        lenCard.addView(perNumRow);

        // —— 总字数 ——
        final TextView totalText = Ui.text(this, "", 14, p.primary);
        totalText.setPadding(0, Ui.dp(this, 18), 0, 0);
        lenCard.addView(totalText);
        LinearLayout totalRow = Ui.row(this);
        SeekBar totalSeek = new SeekBar(this);
        totalSeek.setMax(199); // 1000~200000，步进 1000
        totalSeek.setProgress(Math.min(199, Math.max(0, prefs.totalChars / 1000 - 1)));
        totalRow.addView(totalSeek, new LinearLayout.LayoutParams(0, -2, 1f));
        lenCard.addView(totalRow);
        final EditText totalInput = Ui.input(this, L.t("字数"), p.funcBg, p.textPrimary, p.textSecondary);
        totalInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        totalInput.setGravity(Gravity.CENTER);
        final Switch totalUnlimited = makeSwitch(L.t("不限制"), prefs.totalChars <= 0);
        LinearLayout totalNumRow = Ui.row(this);
        totalNumRow.setPadding(0, Ui.dp(this, 2), 0, 0);
        totalNumRow.addView(totalInput, new LinearLayout.LayoutParams(Ui.dp(this, 110), Ui.dp(this, 44)));
        totalNumRow.addView(totalUnlimited, new LinearLayout.LayoutParams(0, -2, 1f));
        lenCard.addView(totalNumRow);

        // 统一刷新：数值、滑块、输入框、「不限制」三者的显示保持一致
        // syncing 用来吃掉「程序回写滑块」触发的那次回调，否则精确值会被四舍五入到百位
        final boolean[] syncing = {false};
        final Runnable refreshLenUi = () -> {
            syncing[0] = true;
            boolean perUnlimited = prefs.perSegChars <= 0;
            boolean totalUnlimitedOn = prefs.totalChars <= 0;
            perSegText.setText(perUnlimited
                    ? L.t("每一段总结字数：不限制")
                    : L.t("每一段总结字数：约 ") + prefs.perSegChars + L.t(" 字"));
            totalText.setText(totalUnlimitedOn
                    ? L.t("最后总结总字数：不限制")
                    : L.t("最后总结总字数：约 ") + prefs.totalChars + L.t(" 字（用于合并大总结）"));
            perSegSeek.setEnabled(!perUnlimited);
            perSegInput.setEnabled(!perUnlimited);
            totalSeek.setEnabled(!totalUnlimitedOn);
            totalInput.setEnabled(!totalUnlimitedOn);
            if (!perUnlimited) {
                perSegSeek.setProgress(Math.min(199, Math.max(0, prefs.perSegChars / 100 - 1)));
                perSegInput.setText(String.valueOf(prefs.perSegChars));
            } else {
                perSegInput.setText("");
            }
            if (!totalUnlimitedOn) {
                totalSeek.setProgress(Math.min(199, Math.max(0, prefs.totalChars / 1000 - 1)));
                totalInput.setText(String.valueOf(prefs.totalChars));
            } else {
                totalInput.setText("");
            }
            syncing[0] = false;
            refreshLenHint();
        };
        perSegSeek.setOnSeekBarChangeListener(simpleSeek(v -> {
            if (syncing[0]) return;
            prefs.perSegChars = (v + 1) * 100;
            refreshLenUi.run();
        }));
        totalSeek.setOnSeekBarChangeListener(simpleSeek(v -> {
            if (syncing[0]) return;
            prefs.totalChars = (v + 1) * 1000;
            refreshLenUi.run();
        }));
        bindNumberInput(perSegInput, 100, 1000000, v -> {
            prefs.perSegChars = v;
            refreshLenUi.run();
        });
        bindNumberInput(totalInput, 200, 1000000, v -> {
            prefs.totalChars = v;
            refreshLenUi.run();
        });
        perSegUnlimited.setOnCheckedChangeListener((b, checked) -> {
            prefs.perSegChars = checked ? 0 : 600;
            refreshLenUi.run();
        });
        totalUnlimited.setOnCheckedChangeListener((b, checked) -> {
            prefs.totalChars = checked ? 0 : 3000;
            refreshLenUi.run();
        });
        TextView lenNote = Ui.text(this, L.t("字数要求通过 <output_length> 标签发给模型，为软约束，模型会尽量遵守；"
                        + "设为不限制时会明确要求「按内容需要写，不注水也不硬压」。"),
                12, p.textSecondary);
        lenNote.setPadding(0, Ui.dp(this, 10), 0, 0);
        lenNote.setLineSpacing(0, 1.3f);
        lenCard.addView(lenNote);

        lenRecommend = Ui.text(this, "", 12, p.primary);
        lenRecommend.setPadding(0, Ui.dp(this, 6), 0, 0);
        lenRecommend.setLineSpacing(0, 1.35f);
        lenCard.addView(lenRecommend);
        refreshLenUi.run();

        content.addView(lenCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 分段合并设置 =================
        LinearLayout mergeCard = Ui.card(this, p.digitBg);
        mergeCard.addView(Ui.title(this, L.t("分段合并设置"), p.textPrimary));
        Switch mergeSwitch = makeSwitch(L.t("合并为大总结"), prefs.mergeResults);
        mergeSwitch.setOnCheckedChangeListener((b, checked) -> prefs.mergeResults = checked);
        mergeCard.addView(mergeSwitch, Ui.margins(0, Ui.dp(this, 8), 0, 0));
        TextView mergeDesc = Ui.text(this,
                L.t("开启后：模型先逐段总结对话，再把各段总结合并为一个大总结（受总字数约束）。\n")
                        + L.t("关闭后：仅把各段总结按顺序拼接。"),
                12, p.textSecondary);
        mergeDesc.setPadding(0, Ui.dp(this, 4), 0, 0);
        mergeCard.addView(mergeDesc);
        content.addView(mergeCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        // ================= 关于 / GitHub =================
        LinearLayout aboutCard = Ui.card(this, p.digitBg);
        aboutCard.addView(Ui.title(this, L.t("关于"), p.textPrimary));
        String ver = "0.6";
        try {
            ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        TextView aboutName = Ui.text(this, L.t("接话 JieHua · v") + ver, 12, p.textSecondary);
        aboutName.setPadding(0, Ui.dp(this, 6), 0, 0);
        aboutCard.addView(aboutName);
        TextView aboutDesc = Ui.text(this,
                L.t("代码、更新日志和最新安装包都在 GitHub。手机打不开时，可换浏览器或稍后再试。"),
                12, p.textSecondary);
        aboutDesc.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 6));
        aboutCard.addView(aboutDesc);

        aboutCard.addView(divider());
        aboutCard.addView(linkRow(L.t("我的 GitHub 主页"), "github.com/zako11451477",
                "https://github.com/zako11451477"));
        aboutCard.addView(divider());
        aboutCard.addView(linkRow(L.t("项目主页"), "github.com/zako11451477/JieHua",
                "https://github.com/zako11451477/JieHua"));
        aboutCard.addView(divider());
        aboutCard.addView(linkRow(L.t("下载最新版本"), L.t("releases 页面，含 APK 与教程视频"),
                "https://github.com/zako11451477/JieHua/releases/latest"));
        content.addView(aboutCard, Ui.margins(0, Ui.dp(this, 16), 0, Ui.dp(this, 24)));

        updatePromptState();
        setContentView(Ui.withWallpaper(this, Ui.shell(this, root, p.bg, prefs.wallpaper != 0),
                Theme.wallpaperDrawable(this, prefs), p.bg, p.night));
    }

    // ================= 关于页链接 =================

    /** 语言切换：改完立刻重建界面，不用重启应用。 */
    private void pickLanguage() {
        final String[] codes = {"system", "zh", "zh-TW", "en", "ja", "ru"};
        final String[] items = {L.t("跟随系统"), "简体中文", "繁體中文", "English", "日本語", "Русский"};
        int cur = 0;
        for (int i = 0; i < codes.length; i++) {
            if (codes[i].equals(prefs.lang)) {
                cur = i;
                break;
            }
        }
        Dlg.pick(this, L.t("界面语言"), L.t("只影响本应用的界面文字，跟随系统时会按系统语言自动选择。"),
                items, cur, which -> {
                    prefs.lang = codes[which];
                    prefs.save(this);
                    L.apply(this, L.resolve(prefs.lang));
                    recreate();
                });
    }

    /** 完整声明：开启前确认与「查看声明」共用同一段文字。 */
    private void showLooseStatement() {
        Dlg.alert(this, L.t("内容宽松模式说明"), L.t(LOOSE_NOTICE));
    }

    // ================= 自定义供应商 =================

    private View buildProfileRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int ph = Ui.dp(this, 14), pv = Ui.dp(this, 12);
        row.setPadding(ph, pv, ph, pv);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(this, L.t("自定义供应商"), 15, p.textPrimary);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        texts.addView(t);
        profileSub = Ui.text(this, profileSummary(), 12, p.textSecondary);
        profileSub.setPadding(0, Ui.dp(this, 2), 0, 0);
        texts.addView(profileSub);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        row.addView(Ui.text(this, "›", 22, p.textSecondary));

        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(Ui.dp(this, 14));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(p.ripple), null, mask));
        row.setClickable(true);
        row.setOnClickListener(v -> showProfileManager());
        return row;
    }

    private String profileSummary() {
        ArrayList<Prefs.Profile> list = prefs.profiles();
        if (list.isEmpty()) return L.t("还没有保存，点这里新建（例如「小米 mimo」）");
        String cur = prefs.profileName == null ? "" : prefs.profileName;
        if (cur.isEmpty()) cur = list.get(0).name;
        return L.f("当前：%s · 共 %d 个", cur, list.size());
    }

    private void refreshProfileSub() {
        if (profileSub != null) profileSub.setText(profileSummary());
    }

    private void showProfileManager() {
        final ArrayList<Prefs.Profile> list = prefs.profiles();
        String[] items = new String[list.size() + 1];
        items[0] = L.t("＋ 新建供应商");
        for (int i = 0; i < list.size(); i++) items[i + 1] = list.get(i).name;
        Dlg.pick(this, L.t("自定义供应商"),
                L.f("已保存 %d 个，选中即可切换", list.size()), items, -1, which -> {
                    if (which == 0) {
                        editProfile(null);
                        return;
                    }
                    final Prefs.Profile pf = list.get(which - 1);
                    Dlg.pick(this, pf.name, pf.base + "\n" + pf.model,
                            new String[]{L.t("使用这个供应商"), L.t("重命名 / 修改"), L.t("删除")},
                            -1, act -> {
                                if (act == 0) applyProfile(pf);
                                else if (act == 1) editProfile(pf);
                                else confirmDeleteProfile(pf);
                            });
                });
    }

    private void editProfile(Prefs.Profile existing) {
        final boolean isNew = existing == null;
        LinearLayout box = Dlg.shell(this, p);
        box.addView(Dlg.heading(this, p,
                isNew ? L.t("新建自定义供应商") : L.t("编辑自定义供应商"),
                L.t("名称只用于你自己识别，例如「小米 mimo」「公司中转」。")));

        final EditText nameE = Ui.input(this, L.t("名称（例如 小米 mimo）"), p.bg, p.textPrimary, p.textSecondary);
        final EditText baseE = Ui.input(this, "https://…/v1", p.bg, p.textPrimary, p.textSecondary);
        final EditText keyE = Ui.input(this, "sk-…", p.bg, p.textPrimary, p.textSecondary);
        keyE.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final EditText modelE = Ui.input(this, L.t("模型名称"), p.bg, p.textPrimary, p.textSecondary);
        if (!isNew) {
            nameE.setText(existing.name);
            baseE.setText(existing.base);
            keyE.setText(existing.key);
            modelE.setText(existing.model);
        }
        EditText[] fields = {nameE, baseE, keyE, modelE};
        for (EditText e : fields) {
            box.addView(e, Ui.margins(0, Ui.dp(this, 10), 0, 0));
        }

        final android.app.Dialog d = new android.app.Dialog(this);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        LinearLayout bar = Dlg.buttonBar(this, p);
        bar.addView(Dlg.flatButton(this, p, L.t("取消"), p.textSecondary, false, d::dismiss));
        bar.addView(Dlg.flatButton(this, p, L.t("保存"), p.primary, true, () -> {
            String name = nameE.getText().toString().trim();
            String base = baseE.getText().toString().trim();
            String key = keyE.getText().toString().trim();
            String model = modelE.getText().toString().trim();
            if (name.isEmpty()) {
                toast(L.t("名称不能为空"));
                return;
            }
            if (base.isEmpty()) {
                toast(L.t("Base URL 不能为空"));
                return;
            }
            saveProfile(existing, name, base, key, model);
            d.dismiss();
        }));
        box.addView(bar);

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(box);
        d.setContentView(sv, new android.view.ViewGroup.LayoutParams(-1, -2));
        Dlg.showSized(this, d);
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    private void saveProfile(Prefs.Profile existing, String name, String base,
                             String key, String model) {
        ArrayList<Prefs.Profile> list = prefs.profiles();
        String oldName = existing == null ? null : existing.name;
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).name.equals(oldName) || list.get(i).name.equals(name)) {
                list.set(i, new Prefs.Profile(name, base, key, model));
                replaced = true;
                break;
            }
        }
        if (!replaced) list.add(new Prefs.Profile(name, base, key, model));
        prefs.setProfiles(list);
        applyProfile(new Prefs.Profile(name, base, key, model));
        toast(L.t("已保存：") + name);
    }

    private void applyProfile(Prefs.Profile pf) {
        prefs.provider = Prefs.CUSTOM_INDEX;
        prefs.profileName = pf.name;
        prefs.base = pf.base;
        prefs.key = pf.key;
        prefs.model = pf.model;
        prefs.save(this);

        if (baseEdit != null) baseEdit.setText(pf.base);
        if (keyEdit != null) keyEdit.setText(pf.key);
        if (modelEdit != null) modelEdit.setText(pf.model);
        if (providerSpinner != null && providerSpinner.getSelectedItemPosition() != Prefs.CUSTOM_INDEX) {
            spinnerInit[0] = false;
            providerSpinner.setSelection(Prefs.CUSTOM_INDEX);
        }
        if (profileRow != null) profileRow.setVisibility(View.VISIBLE);
        if (balanceText != null) balanceText.setText("");
        refreshProfileSub();
    }

    private void confirmDeleteProfile(final Prefs.Profile pf) {
        Dlg.danger(this, L.t("删除这个供应商？"),
                L.f("「%s」的名称、地址和 Key 会从本机删除，不影响服务商那边的账号。", pf.name),
                L.t("删除"), () -> {
                    ArrayList<Prefs.Profile> list = prefs.profiles();
                    for (int i = 0; i < list.size(); i++) {
                        if (list.get(i).name.equals(pf.name)) {
                            list.remove(i);
                            break;
                        }
                    }
                    prefs.setProfiles(list);
                    if (pf.name.equals(prefs.profileName)) {
                        prefs.profileName = list.isEmpty() ? "" : list.get(0).name;
                        prefs.base = list.isEmpty() ? "" : list.get(0).base;
                        prefs.key = list.isEmpty() ? "" : list.get(0).key;
                        prefs.model = list.isEmpty() ? "" : list.get(0).model;
                    }
                    prefs.save(this);
                    if (baseEdit != null) baseEdit.setText(prefs.base);
                    if (keyEdit != null) keyEdit.setText(prefs.key);
                    if (modelEdit != null) modelEdit.setText(prefs.model);
                    refreshProfileSub();
                    toast(L.t("已删除"));
                });
    }

    /** 字数推荐：段数 × 每段字数 × 1.75，只作参考。 */
    private void refreshLenHint() {
        if (lenRecommend == null) return;
        int seg = prefs.segmentEnabled ? Math.max(1, Math.min(100, prefs.segments)) : 1;
        if (prefs.perSegChars <= 0) {
            lenRecommend.setText(L.t("已设为不限制字数：模型按内容需要写，长对话可能明显变长，"
                    + "输出费用与耗时也会相应增加。"));
            return;
        }
        long rec = Math.round(seg * (double) prefs.perSegChars * 1.75);
        lenRecommend.setText(L.f("推荐总字数约 %d 字（%d 段 × %d 字 × 1.75），仅作参考，不是必须。",
                rec, seg, prefs.perSegChars));
    }

    private View divider() {        View v = new View(this);
        v.setBackgroundColor(Theme.withAlpha(p.textSecondary, 0x24));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(this, 0.7f)));
        lp.setMargins(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        v.setLayoutParams(lp);
        return v;
    }

    /** 可点击的设置行：标题 + 副标题 + 箭头。 */
    private View actionRow(String name, String sub, Runnable action) {
        return actionRow(name, sub, null, action);
    }

    /** 带徽章的设置行：徽章在标题右侧，用于在列表层直接暴露风险。 */
    private View actionRow(String name, String sub, String badge, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int ph = Ui.dp(this, 14), pv = Ui.dp(this, 12);
        row.setPadding(ph, pv, ph, pv);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);

        LinearLayout titleLine = new LinearLayout(this);
        titleLine.setOrientation(LinearLayout.HORIZONTAL);
        titleLine.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(this, name, 15, p.textPrimary);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleLine.addView(t);
        if (badge != null) {
            TextView b = Ui.text(this, badge, 10, p.primary);
            b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Theme.withAlpha(p.primary, 0x22));
            bg.setCornerRadius(Ui.dp(this, 5));
            b.setBackground(bg);
            b.setPadding(Ui.dp(this, 5), Ui.dp(this, 1), Ui.dp(this, 5), Ui.dp(this, 1));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
            blp.leftMargin = Ui.dp(this, 7);
            titleLine.addView(b, blp);
        }
        texts.addView(titleLine, new LinearLayout.LayoutParams(-2, -2));
        TextView s = Ui.text(this, sub, 12, p.textSecondary);
        s.setPadding(0, Ui.dp(this, 2), 0, 0);
        texts.addView(s);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView arrow = Ui.text(this, "›", 22, p.textSecondary);
        arrow.setPadding(Ui.dp(this, 8), 0, 0, 0);
        row.addView(arrow);

        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(Ui.dp(this, 14));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(p.ripple), null, mask));
        row.setClickable(true);
        row.setOnClickListener(v -> action.run());
        return row;
    }

    /** 危险样式行：标题与箭头用红字，用于「解除导入」这类会删数据的操作。 */
    private View dangerRow(String name, String sub, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int ph = Ui.dp(this, 14), pv = Ui.dp(this, 12);
        row.setPadding(ph, pv, ph, pv);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        int red = Dlg.dangerColor(p.night);
        TextView t = Ui.text(this, name, 15, red);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        texts.addView(t);
        TextView s = Ui.text(this, sub, 12, p.textSecondary);
        s.setPadding(0, Ui.dp(this, 2), 0, 0);
        texts.addView(s);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView arrow = Ui.text(this, "›", 22, red);
        arrow.setPadding(Ui.dp(this, 8), 0, 0, 0);
        row.addView(arrow);

        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(Ui.dp(this, 14));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(p.ripple), null, mask));
        row.setClickable(true);
        row.setOnClickListener(v -> action.run());
        return row;
    }

    private String wallStateText() {
        if (prefs.wallpaper == 1) return L.t("当前：已启用壁纸");
        return L.t("当前：无壁纸（纯色背景）");
    }
    /** 自定义壁纸：走系统文件选择器，不申请存储权限。 */
    private void pickCustomWallpaper() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.setType("image/*");
        try {
            startActivityForResult(it, 4);
        } catch (Exception e) {
            toast(L.t("没有可用的相册或文件管理应用"));
        }
    }

    /** 一键回到纯色背景，并回收当前壁纸文件。 */
    private void disableWallpaper() {
        prefs.wallpaper = 0;
        prefs.wallPath = "";
        removeActive();
        prefs.save(this);
        recreate();
    }

    /** 当前壁纸是副本（最多 40MB），关闭时删掉，避免残留。 */
    private void removeActive() {
        try {
            java.io.File wall = new java.io.File(getFilesDir(), "wall");
            java.io.File[] fs = wall.listFiles();
            if (fs == null) return;
            for (java.io.File f : fs) {
                if (f.isFile() && f.getName().startsWith("active_")) f.delete();
            }
        } catch (Exception ignored) {
        }
    }

    /** 壁纸包里已经导入的图片，按导入顺序排列。 */
    private java.io.File[] pkgFiles() {        java.io.File dir = WallpaperZip.dir(this);
        java.io.File[] fs = dir.listFiles();
        if (fs == null) return new java.io.File[0];
        java.util.List<java.io.File> list = new java.util.ArrayList<>();
        for (java.io.File f : fs) {
            if (f.isFile() && WallpaperZip.extOf(f.getName()) != null) list.add(f);
        }
        java.util.Collections.sort(list, (a, b) -> a.getName().compareTo(b.getName()));
        return list.toArray(new java.io.File[0]);
    }

    private void pickWallpaperZip() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.setType("*/*");
        it.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/zip", "application/x-zip-compressed", "application/octet-stream"});
        try {
            startActivityForResult(it, 5);
        } catch (Exception e) {
            toast(L.t("没有可用的文件管理应用"));
        }
    }

    /**
     * 导入新包会先清空上一次解出来的图片，这一步不可撤销，所以先问一句。
     * 没导入过就直接进。
     */
    private void importWallpaperZip(final Uri uri) {
        final java.io.File[] old = pkgFiles();
        if (old.length > 0) {
            Dlg.confirm(this, L.t("替换已导入的壁纸包？"),
                    L.f("当前已导入 %d 张。导入新包会先删掉它们，只保留新包里的图片（ZIP 文件本身不受影响）。",
                            old.length),
                    L.t("继续导入"), () -> doImportZip(uri));
            return;
        }
        doImportZip(uri);
    }

    /** 解压放到后台线程，压缩包可能有几十 MB。 */
    private void doImportZip(final Uri uri) {
        toast(L.t("正在解压壁纸包…"));
        new Thread(() -> {
            String err = null;
            java.io.File[] files = new java.io.File[0];
            try {
                java.util.List<java.io.File> list = WallpaperZip.importZip(this, uri);
                files = list.toArray(new java.io.File[0]);
            } catch (Exception e) {
                err = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            final String ferr = err;
            final java.io.File[] ffiles = files;
            final int skipped = WallpaperZip.lastSkipped;
            final boolean capped = WallpaperZip.lastCapped;
            runOnUiThread(() -> {
                if (ferr != null) {
                    toast(L.t("导入失败：") + ferr);
                    return;
                }
                if (ffiles.length == 0) {
                    toast(L.t("这个 ZIP 里没有找到 JPG / PNG / WebP 图片"));
                    return;
                }
                // 有图被跳过时说明原因，别让人以为导入少了是 Bug
                if (capped) {
                    toast(L.f("已导入 %d 张；其余图片超出 40 张或 60 MB 上限，未导入", ffiles.length));
                } else if (skipped > 0) {
                    toast(L.f("已导入 %d 张，跳过 %d 张超过 12 MB 的图片", ffiles.length, skipped));
                } else {
                    toast(L.f("已导入 %d 张壁纸", ffiles.length));
                }
                showPkgPicker(ffiles);
            });
        }).start();
    }

    private void showPkgPicker(final java.io.File[] files) {
        final String[] names = new String[files.length];
        for (int i = 0; i < files.length; i++) {
            String n = files[i].getName();
            String num = n.substring(1, n.lastIndexOf('.'));
            try {
                num = String.valueOf(Integer.parseInt(num));
            } catch (Exception ignored) {
            }
            names[i] = L.t("壁纸 ") + num;
        }
        android.widget.ListView list = new android.widget.ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setVerticalScrollBarEnabled(false);
        list.setAdapter(new PkgAdapter(files, names));

        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout box = Dlg.shell(this, p);
        box.addView(Dlg.heading(this, p, L.f("选择一张作为壁纸（共 %d 张）", files.length), null));
        int listH = Math.min(Ui.dp(this, 380), Math.round(
                getResources().getDisplayMetrics().heightPixels * 0.52f));
        box.addView(list, new LinearLayout.LayoutParams(-1, listH));
        LinearLayout bar = Dlg.buttonBar(this, p);
        bar.addView(Dlg.flatButton(this, p, L.t("取消"), p.textSecondary, false, dlg::dismiss));
        box.addView(bar);
        dlg.setContentView(box, new android.view.ViewGroup.LayoutParams(-1, -2));
        list.setOnItemClickListener((parent, view, position, id) -> {
            dlg.dismiss();
            applyPkgWallpaper(files[position]);
        });
        Dlg.showSized(this, dlg);
    }

    private void applyPkgWallpaper(final java.io.File src) {
        try {
            java.io.File dest = WallpaperZip.activate(this, src);
            prefs.wallPath = dest.getAbsolutePath();
            prefs.wallpaper = 1;
            prefs.save(this);
            toast(L.t("已应用壁纸"));
            showWallHintOrReload(dest);
        } catch (Exception e) {
            toast(L.t("应用失败：") + e.getMessage());
        }
    }

    /** 先看尺寸提示，没有提示再刷新界面。 */
    private void showWallHintOrReload(java.io.File f) {
        String[] hint = wallHint(f);
        if (hint != null) {
            Dlg.alert(this, hint[0], hint[1], this::recreate);
        } else {
            recreate();
        }
    }

    /**
     * 壁纸尺寸提示：横图配竖屏、竖图配横屏、极端比例、分辨率过低各给一句。
     * 没有明显问题返回 null，不打扰用户。
     */
    private String[] wallHint(java.io.File f) {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        int w = o.outWidth;
        int h = o.outHeight;
        if (w <= 0 || h <= 0) return null;
        float ratio = w / (float) h;
        if (isPortraitScreen() && ratio > 1.05f) {
            return new String[]{L.t("这是一张横向壁纸"),
                    L.t("当前是竖屏，横向图会被裁掉两边，可能影响显示效果。\n\n"
                            + "推荐换一张竖图，或者横屏使用本应用。")};
        }
        if (!isPortraitScreen() && ratio < 0.95f) {
            return new String[]{L.t("这是一张竖向壁纸"),
                    L.t("当前是横屏，竖向图会被裁掉上下，可能影响显示效果。\n\n"
                            + "推荐换一张横图，或者竖屏使用本应用。")};
        }
        if (ratio > 2.2f || ratio < 0.45f) {
            return new String[]{L.t("这张图比例很极端"),
                    L.f("图片尺寸 %d×%d，铺满屏幕会裁掉大部分画面。\n\n建议换一张接近手机屏幕比例的图。", w, h)};
        }
        if (Math.min(w, h) < 720) {
            return new String[]{L.t("这张图分辨率偏低"),
                    L.f("图片只有 %d×%d，放大到全屏可能发虚。\n\n建议换一张长边 1080 以上的图。", w, h)};
        }
        return null;
    }

    private boolean isPortraitScreen() {
        return getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_PORTRAIT;
    }

    /** 解除导入：删掉壁纸包解出来的所有图片，并关闭当前壁纸。 */
    private void removePkgImports() {
        final java.io.File[] files = pkgFiles();
        if (files.length == 0) {
            toast(L.t("没有已导入的壁纸"));
            return;
        }
        Dlg.danger(this, L.t("解除壁纸包导入？"),
                L.f("将删除已导入的 %d 张图片，同时关闭当前壁纸，回到纯色背景。\n\n"
                        + "删除后不可撤销；想再用需要重新导入 ZIP（ZIP 文件本身不受影响）。", files.length),
                L.t("删除"), () -> {
                    int gone = WallpaperZip.clearImports(this);
                    prefs.wallpaper = 0;
                    prefs.wallPath = "";
                    prefs.save(this);
                    toast(L.f("已删除 %d 张已导入的壁纸", gone));
                    recreate();
                });
    }

    /** 带缩略图的选择列表：图片是用户自己导入的，可以安全预览。 */
    private class PkgAdapter extends android.widget.BaseAdapter {        private final java.io.File[] files;
        private final String[] names;

        PkgAdapter(java.io.File[] files, String[] names) {
            this.files = files;
            this.names = names;
        }

        @Override
        public int getCount() {
            return files.length;
        }

        @Override
        public Object getItem(int i) {
            return files[i];
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View convert, android.view.ViewGroup parent) {
            LinearLayout row = new LinearLayout(SettingsActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(SettingsActivity.this, 20), Ui.dp(SettingsActivity.this, 8),
                    Ui.dp(SettingsActivity.this, 20), Ui.dp(SettingsActivity.this, 8));

            android.widget.ImageView thumb = new android.widget.ImageView(SettingsActivity.this);
            int size = Ui.dp(SettingsActivity.this, 52);
            thumb.setLayoutParams(new LinearLayout.LayoutParams(size, size));
            thumb.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(p.funcBg);
            mask.setCornerRadius(Ui.dp(SettingsActivity.this, 10));
            thumb.setBackground(mask);
            thumb.setClipToOutline(true);
            android.graphics.Bitmap bmp = Theme.thumb(files[i].getAbsolutePath(),
                    Ui.dp(SettingsActivity.this, 96));
            if (bmp != null) thumb.setImageBitmap(bmp);
            row.addView(thumb);

            TextView t = Ui.text(SettingsActivity.this, names[i], 15, p.textPrimary);
            t.setPadding(Ui.dp(SettingsActivity.this, 14), 0, 0, 0);
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            return row;
        }
    }

    private View linkRow(String name, String sub, String url) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int ph = Ui.dp(this, 14), pv = Ui.dp(this, 12);
        row.setPadding(ph, pv, ph, pv);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(this, name, 15, p.textPrimary);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        texts.addView(t);
        TextView s = Ui.text(this, sub, 12, p.textSecondary);
        s.setPadding(0, Ui.dp(this, 2), 0, 0);
        texts.addView(s);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView arrow = Ui.text(this, "›", 22, p.textSecondary);
        arrow.setPadding(Ui.dp(this, 8), 0, 0, 0);
        row.addView(arrow);

        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(Ui.dp(this, 14));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(p.ripple), null, mask));
        row.setClickable(true);
        row.setOnClickListener(v -> openLink(url));
        return row;
    }

    private void openLink(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            // 没有浏览器时兜底：把链接放进剪贴板，用户可自行粘贴
            try {
                android.content.ClipboardManager cm =
                        (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("url", url));
                Toast.makeText(this, L.t("没有可打开网页的应用，链接已复制"), Toast.LENGTH_LONG).show();
            } catch (Exception ignored) {
                Toast.makeText(this, url, Toast.LENGTH_LONG).show();
            }
        }
    }

    // ================= 电池与后台 =================

    /** 是否已被系统纳入电池优化白名单。 */
    private boolean ignoringBatteryOpt() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    private String batteryStatusLine() {
        return ignoringBatteryOpt()
                ? L.t("当前状态：已不受电池优化限制 ✓")
                : L.t("当前状态：仍受电池优化限制，长时间总结可能被系统挂断");
    }

    private void refreshBatteryState() {
        if (batteryState != null) {
            batteryState.setText(batteryStatusLine());
            batteryState.setTextColor(ignoringBatteryOpt() ? p.primary : p.textSecondary);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshBatteryState();
        // 从设置向导返回时，把新填的 Key / 地址 / 模型同步进输入框
        prefs = Prefs.load(this);
        if (baseEdit != null && !baseEdit.getText().toString().trim().equals(prefs.base)) {
            baseEdit.setText(prefs.base);
        }
        if (keyEdit != null && !keyEdit.getText().toString().trim().equals(prefs.key)) {
            keyEdit.setText(prefs.key);
        }
        if (modelEdit != null && !modelEdit.getText().toString().trim().equals(prefs.model)) {
            modelEdit.setText(prefs.model);
        }
    }

    private void showBatteryDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        box.setPadding(pad, pad, pad, pad);
        GradientDrawable boxBg = new GradientDrawable();
        boxBg.setColor(p.digitBg);
        boxBg.setCornerRadius(Ui.dp(this, 24));
        box.setBackground(boxBg);

        TextView title = Ui.text(this, L.t("后台运行设置"), 18, p.textPrimary);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        box.addView(title);

        TextView status = Ui.text(this, batteryStatusLine(), 13,
                ignoringBatteryOpt() ? p.primary : p.textSecondary);
        status.setPadding(0, Ui.dp(this, 6), 0, 0);
        box.addView(status);

        box.addView(stepLabel(L.t("第 1 步 · 先点这里授权")));
        TextView s1 = Ui.text(this, L.t("系统会弹出「是否允许在后台运行」的授权框，选「允许」即可。"),
                13, p.textSecondary);
        s1.setPadding(0, Ui.dp(this, 4), 0, 0);
        box.addView(s1);

        final Dialog[] holder = new Dialog[1];
        Button allowBtn = Ui.button(this,
                ignoringBatteryOpt() ? L.t("已允许 ✓（点此重新检查）") : L.t("允许后台运行"),
                p.primary, p.onPrimary, p.ripple);
        allowBtn.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
            requestIgnoreBattery();
        });
        LinearLayout.LayoutParams allowLp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 46));
        allowLp.setMargins(0, Ui.dp(this, 10), 0, 0);
        box.addView(allowBtn, allowLp);

        box.addView(stepLabel(L.t("第 2 步 · 仍被中断时手动设置")));
        TextView s2 = Ui.text(this,
                L.t("如果总结还是被打断，说明系统有自己的一套耗电管理（各品牌位置不同，只能自己进设置里找）。")
                        + L.t("找到后把「对话总结」设为完全允许后台："),
                13, p.textSecondary);
        s2.setPadding(0, Ui.dp(this, 4), 0, 0);
        box.addView(s2);

        TextView paths = Ui.text(this,
                L.t("OPPO / 一加 / realme\n")
                        + L.t("设置 → 电池 → 应用耗电管理 → 接话 → 完全允许后台行为\n\n")
                        + L.t("小米 / 红米\n")
                        + L.t("设置 → 应用设置 → 应用管理 → 接话 → 省电策略 → 无限制\n\n")
                        + L.t("华为 / 荣耀\n")
                        + L.t("设置 → 电池 → 应用启动管理 → 接话 → 关闭「自动管理」并全部允许\n\n")
                        + "vivo / iQOO\n"
                        + L.t("设置 → 电池 → 后台耗电管理 → 接话 → 允许后台高耗电\n\n")
                        + L.t("三星\n")
                        + L.t("设置 → 电池 → 后台使用限制 → 从「休眠应用」中移除\n\n")
                        + L.t("其他安卓\n")
                        + L.t("设置 → 应用 → 接话 → 电池 → 不受限制"),
                12, p.textPrimary);
        paths.setLineSpacing(Ui.dp(this, 3), 1.15f);
        int pp = Ui.dp(this, 14);
        paths.setPadding(pp, pp, pp, pp);
        GradientDrawable pathsBg = new GradientDrawable();
        pathsBg.setColor(p.bg);
        pathsBg.setCornerRadius(Ui.dp(this, 16));
        paths.setBackground(pathsBg);
        LinearLayout.LayoutParams pathsLp = new LinearLayout.LayoutParams(-1, -2);
        pathsLp.setMargins(0, Ui.dp(this, 10), 0, 0);
        box.addView(paths, pathsLp);

        TextView openApp = Ui.text(this, L.t("打开本应用的系统设置页（从这里进电池）"), 13, p.primary);
        openApp.setPadding(0, Ui.dp(this, 14), 0, 0);
        openApp.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
            try {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
            } catch (Exception e) {
                toast(L.t("无法打开应用设置，请手动进入系统设置查找"));
            }
        });
        box.addView(openApp);

        TextView close = Ui.text(this, L.t("关闭"), 14, p.textSecondary);
        close.setGravity(android.view.Gravity.CENTER);
        close.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 4));
        close.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        box.addView(close);

        ScrollView dialogScroll = new ScrollView(this);
        dialogScroll.setVerticalScrollBarEnabled(false);
        dialogScroll.addView(box);
        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        dlg.setContentView(dialogScroll, new android.view.ViewGroup.LayoutParams(-1, -2));
        holder[0] = dlg;
        dlg.show();
        android.view.Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
                    android.graphics.Color.TRANSPARENT));
            int m = Ui.dp(this, 24);
            w.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setDimAmount(0.5f);
            w.getDecorView().setPadding(m, m, m, m);
        }
    }

    /** 弹窗里的步骤小标题，用主色区分。 */
    private TextView stepLabel(String s) {
        TextView t = Ui.text(this, s, 13, p.primary);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setPadding(0, Ui.dp(this, 18), 0, 0);
        return t;
    }

    /** 直接弹系统授权框（最可靠）。 */
    private void requestIgnoreBattery() {
        if (ignoringBatteryOpt()) {
            toast(L.t("已经是「不受电池优化限制」状态"));
            refreshBatteryState();
            return;
        }
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
                return;
            } catch (Exception ignored) {
            }
        }
        openNativeBatteryList();
    }

    private void openNativeBatteryList() {
        try {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Exception e2) {
                toast(L.t("无法打开系统设置，请手动进入 设置 → 电池"));
            }
        }
    }

    /** 主题色块：圆点 + 名称，点击立即生效。 */
    private View themeCell(final int idx) {
        final String key = Theme.KEYS[idx];
        final boolean sel = key.equals(prefs.theme);

        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        cell.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));

        View dot = new View(this);
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        if (Theme.AUTO.equals(key)) {
            gd.setColors(new int[]{0xFF6C4EB8, 0xFF2F7FA8, 0xFF2E8B57});
            gd.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
        } else {
            gd.setColor(Theme.swatch(key, p.night));
        }
        if (sel) gd.setStroke(Ui.dp(this, 3), p.textPrimary);
        dot.setBackground(gd);
        int size = Ui.dp(this, 40);
        cell.addView(dot, new LinearLayout.LayoutParams(size, size));

        TextView name = Ui.text(this, L.t(Theme.NAMES[idx]), 11,
                sel ? p.primary : p.textSecondary);
        if (sel) name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setPadding(0, Ui.dp(this, 6), 0, 0);
        cell.addView(name);

        cell.setOnClickListener(v -> {
            if (key.equals(prefs.theme)) {
                toast(L.t("已经是「") + Theme.name(key) + "」");
                return;
            }
            prefs.theme = key;
            prefs.save(this);
            recreate();
        });
        return cell;
    }

    private Switch makeSwitch(String label, boolean checked) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(15);
        s.setTextColor(p.textPrimary);
        s.setChecked(checked);
        s.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        // 系统开关默认用壁纸取色的强调色，和这里的手调主题常常撞色；直接按主题上色
        ColorStateList track = new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{p.primary, p.surfaceVar});
        ColorStateList thumb = new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{p.onPrimary, Theme.blend(p.textSecondary, p.bg, 0.45f)});
        s.setTrackTintList(track);
        s.setThumbTintList(thumb);
        return s;
    }

    private interface SeekCallback {
        void onProgress(int v);
    }

    private interface IntCallback {
        void onValue(int v);
    }

    /**
     * 数字输入框：失焦或按完成键时再提交，避免边打字边把中间值写进设置。
     * 超出范围的值会被夹到最近的有效值，并回写到输入框。
     */
    private void bindNumberInput(final EditText e, final int min, final int max, final IntCallback cb) {
        final String[] last = {e.getText().toString().trim()};
        e.setOnEditorActionListener((v, actionId, event) -> {
            applyNumber(e, min, max, cb, last);
            return false;
        });
        e.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) applyNumber(e, min, max, cb, last);
        });
    }

    private void applyNumber(EditText e, int min, int max, IntCallback cb, String[] last) {
        String raw = e.getText().toString().trim();
        // 清空后离开：恢复上一次的有效值，而不是悄悄写成最小值
        if (raw.isEmpty()) {
            e.setText(last[0]);
            return;
        }
        int v;
        try {
            v = Integer.parseInt(raw);
        } catch (Exception ex) {
            v = min;
        }
        v = Math.max(min, Math.min(max, v));
        String text = String.valueOf(v);
        e.setText(text);
        last[0] = text;
        if (e.hasFocus()) e.clearFocus();
        cb.onValue(v);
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
                ? L.t("当前：内置提示词")
                : L.t("当前：自定义 · ") + prefs.promptName);
    }

    private void queryBalance() {
        syncFromViews();
        if (prefs.key.trim().isEmpty()) {
            toast(L.t("请先填写 API Key"));
            return;
        }
        balanceText.setText(L.t("查询中…"));
        new Thread(() -> {
            try {
                final String r = Summarizer.balance(prefs);
                runOnUiThread(() -> balanceText.setText(r));
            } catch (Exception e) {
                runOnUiThread(() -> balanceText.setText(L.t("查询失败：") + e.getMessage()));
            }
        }).start();
    }

    private void fetchModels() {
        syncFromViews();
        if (prefs.key.trim().isEmpty()) {
            toast(L.t("请先填写 API Key"));
            return;
        }
        if (prefs.base.trim().isEmpty()) {
            toast(L.t("请先填写 Base URL"));
            return;
        }
        toast(L.t("正在获取模型列表…"));
        new Thread(() -> {
            try {
                final java.util.ArrayList<String> ids = Summarizer.models(prefs);
                runOnUiThread(() -> {
                    final String[] items = ids.toArray(new String[0]);
                    Dlg.pick(this, L.f("选择模型（共 %d 个）", ids.size()),
                            L.t("点一项直接填入下方的模型名输入框。"),
                            items, -1, which -> {
                                modelEdit.setText(items[which]);
                                toast(L.t("已选择 ") + items[which]);
                            });
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast(L.t("获取模型列表失败：") + e.getMessage()));
            }
        }).start();
    }

    private void syncFromViews() {
        prefs.base = baseEdit.getText().toString().trim();
        prefs.key = keyEdit.getText().toString().trim();
        prefs.model = modelEdit.getText().toString().trim();
        if (appendEdit != null) prefs.appendPrompt = appendEdit.getText().toString().trim();
        if (searchBaseEdit != null) prefs.searchBase = searchBaseEdit.getText().toString().trim();
        if (searchKeyEdit != null) prefs.searchKey = searchKeyEdit.getText().toString().trim();
    }

    @Override
    protected void onPause() {
        syncFromViews();
        prefs.save(this);
        super.onPause();
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 10);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 10 && grantResults.length > 0
                && grantResults[0] != PackageManager.PERMISSION_GRANTED) {
            toast(L.t("未允许通知：后台保活仍会尝试运行，但通知栏不显示状态"));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 4 && resultCode == RESULT_OK && data != null && data.getData() != null) {
            saveCustomWallpaper(data.getData());
            return;
        }
        if (requestCode == 5 && resultCode == RESULT_OK && data != null && data.getData() != null) {
            importWallpaperZip(data.getData());
            return;
        }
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
                    toast(L.t("文件内容为空"));
                    return;
                }
                prefs.prompt = sb.toString().trim();
                prefs.promptName = displayName(uri);
                updatePromptState();
                toast(L.t("已导入自定义提示词"));
            } catch (Exception e) {
                toast(L.t("导入失败：") + e.getMessage());
            }
        }
    }

    /** 复制到私有目录：SAF 的 URI 重启后可能失效，必须落盘。 */
    private void saveCustomWallpaper(Uri uri) {
        InputStream in = null;
        java.io.FileOutputStream out = null;
        try {
            java.io.File dir = new java.io.File(getFilesDir(), "wall");
            if (!dir.exists() && !dir.mkdirs()) {
                toast(L.t("无法创建壁纸目录"));
                return;
            }
            java.io.File dest = new java.io.File(dir, "active_" + System.currentTimeMillis() + ".img");
            in = getContentResolver().openInputStream(uri);
            if (in == null) {
                toast(L.t("无法读取这张图片"));
                return;
            }
            out = new java.io.FileOutputStream(dest);
            byte[] buf = new byte[16384];
            int n;
            long total = 0;
            boolean over = false;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > 40L * 1024 * 1024) {
                    over = true;   // 超限就整张拒绝，别把半张图当壁纸用
                    break;
                }
                out.write(buf, 0, n);
            }
            out.flush();
            out.close();
            out = null;
            if (over) {
                dest.delete();
                toast(L.t("这张图超过 40 MB，请先压缩到 10 MB 以内再选"));
                return;
            }

            java.io.File[] olds = dir.listFiles();
            if (olds != null) {
                for (java.io.File f : olds) {
                    if (f.isFile() && f.getName().startsWith("active_")
                            && !f.getName().equals(dest.getName())) {
                        f.delete();
                    }
                }
            }

            android.graphics.BitmapFactory.Options probe = new android.graphics.BitmapFactory.Options();
            probe.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(dest.getAbsolutePath(), probe);
            if (probe.outWidth <= 0 || probe.outHeight <= 0) {
                dest.delete();
                toast(L.t("这张图无法解码，换一张试试"));
                return;
            }
            prefs.wallPath = dest.getAbsolutePath();
            prefs.wallpaper = 1;
            prefs.save(this);
            toast(L.t("已应用自定义壁纸"));
            showWallHintOrReload(dest);
        } catch (Exception e) {
            toast(L.t("设置失败：") + e.getMessage());
        } finally {
            try {
                if (in != null) in.close();
            } catch (Exception ignored) {
            }
            try {
                if (out != null) out.close();
            } catch (Exception ignored) {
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
        return L.t("文件");
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
