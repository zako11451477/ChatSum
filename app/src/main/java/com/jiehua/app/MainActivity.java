package com.jiehua.app;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;

/**
 * 主界面：上传 zip →（可选 AI 分析结构）→ 勾选对话 → 分段/合并总结 → 按对话批量导出 TXT。
 * 整页只有一个 ListView 滚动容器。
 */
public class MainActivity extends Activity {

    private static class Result {
        String title, text;
        /** 原始对话，导出附件时要靠它在压缩包里找回文件本体。 */
        ZipParser.Conv src;

        Result(String title, String text) {
            this.title = title;
            this.text = text;
        }
    }

    private P p;
    private Prefs prefs;
    private final ArrayList<ZipParser.Conv> convs = new ArrayList<>();
    private final ArrayList<Result> results = new ArrayList<>();
    private final HashMap<String, ArrayList<String>> partialSegments = new HashMap<>();
    /** 本轮总结用到的缓存键：停止时只清这些，别把别的对话的进度一起抹掉。 */
    private final HashSet<String> runKeys = new HashSet<>();
    private volatile boolean summaryRunning;
    private volatile boolean stopRequested;
    /** 界面已经销毁：后台线程回来时就别再碰控件了。 */
    private volatile boolean activityGone;
    /** 上传的压缩包，导出附件时要用它二次读取（第一次解析只读了 JSON）。 */
    private Uri lastZipUri;
    private boolean lastWasZip;
    /** 本次运行被服务商整段拒绝、只能跳过的段数（工作线程写，主线程在结束后读）。 */
    private int skippedSegCount;
    /** 有段虽然保住了，但里面跳过了几轮/几小块。 */
    private int partialSkipCount;
    /** 单个对话的额外请求预算：抢救只在被拒后发生，仍要有上限，避免极端内容无限烧钱。 */
    private int salvageBudget;
    private BaseAdapter adapter;
    private TextView uploadInfo, progressText, emptyHint, setupBanner, stageText;
    private WaveProgress bar, stageBar;
    private EditText fileName;
    private Button startBtn, aiBtn, stopBtn;
    private LinearLayout convProgBox;
    private LinearLayout exportCard;
    private final ArrayList<TextView> convLabels = new ArrayList<>();
    private final ArrayList<WaveProgress> convBars = new ArrayList<>();
    private String appliedTheme;
    private String appliedWallPath;
    private String appliedLang;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Prefs.load(this);
        L.apply(this, L.resolve(prefs.lang));
        p = P.obtain(this, prefs);
        appliedTheme = prefs.theme;
        appliedWallPath = prefs.wallPath;
        appliedLang = prefs.lang;

        // 上一次「停止」留下的取消标记不能带进新界面，否则 AI 分析会立刻报「请求已取消」
        Summarizer.CANCELLED = false;

        // 磁盘上的分段进度：App 被杀掉之后也能接着上次继续
        SegStore.load(this, partialSegments);

        // Android 15+ 强制 edge-to-edge，这里主动声明并自己处理系统栏内边距，
        // 免得标题被状态栏压住、底部按钮被手势条盖住。
        applySystemBars();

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
        TextView title = Ui.display(this, L.t("对话总结"), p.textPrimary);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        Button settings = Ui.textButton(this, L.t("高级设置"), p.primary, p.ripple);
        settings.setTextSize(13);
        settings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        LinearLayout.LayoutParams setLp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 40));
        setLp.leftMargin = Ui.dp(this, 10);
        header.addView(settings, setLp);
        root.addView(header);

        // 未配置 API 时的提示条：点一下回到设置向导
        setupBanner = Ui.text(this, L.t("还没有配置 API Key，点这里完成设置 →"), 13, p.primary);
        setupBanner.setGravity(Gravity.CENTER);
        setupBanner.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        GradientDrawable bannerBg = new GradientDrawable();
        bannerBg.setColor(Theme.withAlpha(p.primary, 0x1C));
        bannerBg.setCornerRadius(Ui.dp(this, 18));
        setupBanner.setBackground(bannerBg);
        setupBanner.setOnClickListener(v ->
                startActivity(new Intent(this, SetupWizardActivity.class)));
        root.addView(setupBanner, Ui.margins(0, Ui.dp(this, 14), 0, 0));
        setupBanner.setVisibility(prefs.key.trim().isEmpty() ? View.VISIBLE : View.GONE);

        ListView listView = new ListView(this);
        listView.setDividerHeight(0);
        listView.setBackgroundColor(0x00000000);
        listView.setClipToPadding(false);
        listView.setVerticalScrollBarEnabled(false);

        // ---------- header：上传卡片 + AI 分析 + 列表标题 ----------
        LinearLayout headerView = new LinearLayout(this);
        headerView.setOrientation(LinearLayout.VERTICAL);

        LinearLayout uploadCard = Ui.hero(this, p.primaryContainer, p.tertiaryContainer);
        uploadCard.setForeground(null);
        uploadCard.setOnClickListener(v -> selectZip());
        Ui.pressSpring(uploadCard);
        TextView upTitle = Ui.headline(this, L.t("上传对话文件"), p.onPrimaryContainer);
        uploadCard.addView(upTitle);
        TextView upSub = Ui.text(this,
                L.t("支持 zip / txt / json，点击选择文件"), 13,
                Theme.withAlpha(p.onPrimaryContainer, 0xC4));
        upSub.setPadding(0, Ui.dp(this, 6), 0, 0);
        uploadCard.addView(upSub);

        LinearLayout upRow = Ui.row(this);
        upRow.setPadding(0, Ui.dp(this, 16), 0, 0);
        TextView pick = Ui.chip(this, L.t("选择文件"), p.primary, p.onPrimary);
        upRow.addView(pick);
        uploadInfo = Ui.text(this, L.t("尚未选择文件"), 12, p.onPrimaryContainer);
        uploadInfo.setSingleLine(true);
        uploadInfo.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(0, -2, 1f);
        infoLp.leftMargin = Ui.dp(this, 12);
        upRow.addView(uploadInfo, infoLp);
        uploadCard.addView(upRow);

        headerView.addView(uploadCard, Ui.margins(0, Ui.dp(this, 18), 0, 0));

        // 次级主操作用 tonal（浅容器色 + 深文字），不用高饱和实心色抢「开始总结」的位置
        aiBtn = Ui.button(this, L.t("AI 分析文件结构（提高读取准确度）"), p.funcBg, p.funcText, p.ripple);
        aiBtn.setTextSize(14);
        aiBtn.setOnClickListener(v -> aiAnalyze());
        LinearLayout.LayoutParams aiLp = Ui.margins(0, Ui.dp(this, 12), 0, 0);
        aiLp.height = Ui.dp(this, 48);
        headerView.addView(aiBtn, aiLp);

        LinearLayout listHeader = Ui.row(this);
        listHeader.setPadding(Ui.dp(this, 4), Ui.dp(this, 24), Ui.dp(this, 4), Ui.dp(this, 4));
        listHeader.addView(Ui.title(this, L.t("文件解析结果 · 选择要总结的对话"), p.textPrimary),
                new LinearLayout.LayoutParams(0, -2, 1f));
        TextView selectAll = Ui.text(this, L.t("全选 / 全不选"), 13, p.primary);
        selectAll.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), 0, Ui.dp(this, 6));
        selectAll.setOnClickListener(v -> toggleAll());
        Ui.pressSpring(selectAll);
        listHeader.addView(selectAll);
        headerView.addView(listHeader);

        TextView renameHint = Ui.text(this,
                L.t("长按任意条目可以改名，导出时就按这个名字生成 TXT"), 12, p.textSecondary);
        renameHint.setPadding(Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 4), 0);
        headerView.addView(renameHint);

        emptyHint = Ui.text(this, L.t("上传文件后，这里会列出对话\n点击条目勾选需要总结的内容"), 13, p.textSecondary);
        emptyHint.setGravity(Gravity.CENTER);
        emptyHint.setPadding(0, Ui.dp(this, 32), 0, Ui.dp(this, 16));
        headerView.addView(emptyHint);

        listView.addHeaderView(headerView, null, false);

        // ---------- footer：开始按钮 + 进度 + 导出 ----------
        LinearLayout footerView = new LinearLayout(this);
        footerView.setOrientation(LinearLayout.VERTICAL);
        footerView.setPadding(0, 0, 0, Ui.dp(this, 12));

        startBtn = Ui.button(this, L.t("点击开始总结对话"), p.primary, p.onPrimary, p.ripple);
        startBtn.setOnClickListener(v -> startSummary());
        LinearLayout.LayoutParams startLp = Ui.margins(0, Ui.dp(this, 18), 0, 0);
        startLp.height = Ui.dp(this, 58);
        footerView.addView(startBtn, startLp);

        // 停止按钮：与开始按钮占同一位置，只在总结进行时显示
        stopBtn = Ui.button(this, L.t("停止总结"),
                Theme.withAlpha(Dlg.dangerColor(p.night), p.night ? 0x22 : 0x14),
                Dlg.dangerColor(p.night), p.ripple);
        stopBtn.setOnClickListener(v -> requestStop());
        stopBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams stopLp = Ui.margins(0, Ui.dp(this, 18), 0, 0);
        stopLp.height = Ui.dp(this, 58);
        footerView.addView(stopBtn, stopLp);

        // 总进度：所有已勾选对话的完成比例（M3 Expressive 波浪条）
        bar = new WaveProgress(this);
        bar.setColors(p.primary, Theme.withAlpha(p.primary, 0x22));
        bar.setVisibility(View.GONE);
        footerView.addView(bar, Ui.margins(0, Ui.dp(this, 14), 0, 0));

        // 阶段：文字在前（写明这一步在干什么 + xx/xx），条形在后
        stageText = Ui.text(this, "", 12, p.primary);
        stageText.setVisibility(View.GONE);
        footerView.addView(stageText, Ui.margins(0, Ui.dp(this, 10), 0, 0));
        stageBar = new WaveProgress(this);
        stageBar.setColors(p.primary, Theme.withAlpha(p.primary, 0x22));
        stageBar.setVisibility(View.GONE);
        footerView.addView(stageBar, Ui.margins(0, Ui.dp(this, 6), 0, 0));

        // 每个对话一行：文件名 + 当前动作 + 自己的进度条
        convProgBox = new LinearLayout(this);
        convProgBox.setOrientation(LinearLayout.VERTICAL);
        convProgBox.setVisibility(View.GONE);
        footerView.addView(convProgBox, Ui.margins(0, Ui.dp(this, 12), 0, 0));

        progressText = Ui.text(this, "", 12, p.textSecondary);
        progressText.setVisibility(View.GONE);
        progressText.setLineSpacing(Ui.dp(this, 2), 1.25f);
        footerView.addView(progressText, Ui.margins(0, Ui.dp(this, 8), 0, 0));

        exportCard = Ui.card(this, p.digitBg, p.outline);
        exportCard.setVisibility(View.GONE); // 没总结完就没东西可导，先不占位
        exportCard.addView(Ui.title(this, L.t("导出总结对话 TXT（一个对话一个文件）"), p.textPrimary));
        exportCard.addView(Ui.text(this, L.t("压缩包里能找到的附件会一并复制到同一个文件夹。"),
                12, p.textSecondary), Ui.margins(0, Ui.dp(this, 6), 0, 0));
        LinearLayout exportRow = Ui.row(this);
        exportRow.setPadding(0, Ui.dp(this, 14), 0, 0);
        fileName = Ui.input(this, L.t("文件名前缀（留空则直接用对话名）"), p.bg, p.textPrimary, p.textSecondary);
        exportRow.addView(fileName, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView ext = Ui.text(this, ".txt", 15, p.textSecondary);
        ext.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        exportRow.addView(ext);
        Button saveBtn = Ui.button(this, L.t("保存到"), p.opBg, p.opText, p.ripple);
        saveBtn.setOnClickListener(v -> exportTxt());
        exportRow.addView(saveBtn, new LinearLayout.LayoutParams(-2, Ui.dp(this, 50)));
        exportCard.addView(exportRow);
        footerView.addView(exportCard, Ui.margins(0, Ui.dp(this, 18), 0, Ui.dp(this, 8)));

        listView.addFooterView(footerView, null, false);

        adapter = new ConvAdapter();
        listView.setAdapter(adapter);
        root.addView(listView, new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(Ui.withWallpaper(this, Ui.shell(this, root, p.bg, prefs.wallpaper != 0),
                Theme.wallpaperDrawable(this, prefs), p.bg, p.night));

        Ui.entrance(header, 0);
        Ui.entrance(uploadCard, 40);
        Ui.entrance(aiBtn, 80);
        Ui.entrance(startBtn, 80);

        if (!prefs.wizardDone) {
            startActivity(new Intent(this, SetupWizardActivity.class));
        }
    }

    /**
     * Android 15 起系统强制 edge-to-edge，setStatusBarColor 也变成了空操作。
     * 统一在 API 30+ 走 WindowInsetsController，低版本退回旧接口。
     */
    private void applySystemBars() {
        Ui.systemBars(this, p);
    }

    @Override
    protected void onResume() {
        super.onResume();
        prefs = Prefs.load(this);
        if (setupBanner != null) {
            setupBanner.setVisibility(prefs.key.trim().isEmpty() ? View.VISIBLE : View.GONE);
        }
        if (!summaryRunning && (!prefs.theme.equals(appliedTheme)
                || !prefs.wallPath.equals(appliedWallPath)
                || !prefs.lang.equals(appliedLang))) {
            recreate();
        }
    }

    @Override
    protected void onDestroy() {
        // 用户真的退出了（back / 划掉），就立刻掐断后台请求：
        // 否则界面没了，请求还在烧钱，结果写进一个已经销毁的 Activity。
        // 主题切换、语言切换会走 recreate()，那种情况要继续跑。
        if (summaryRunning && !isChangingConfigurations()) {
            stopRequested = true;
            Summarizer.CANCELLED = true;
            Summarizer.cancelActive();
            clearRunProgress();
        }
        activityGone = true;
        if (summaryRunning) {
            SummaryKeepAliveService.stop(this);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        super.onDestroy();
    }

    private final Summarizer.RetryListener retryListener =
            (retryNumber, maxRetries, delayMs, reason) -> runOnUiThread(() ->
                    progressText.setText(L.t("网络波动：") + reason + "，"
                            + Math.max(1, delayMs / 1000) + L.t(" 秒后自动重试 ")
                            + retryNumber + "/" + maxRetries + L.t("，无需操作")));

    // ---------------- 文件选择 / 导出 ----------------

    private void selectZip() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/zip", "application/x-zip-compressed",
                "application/json", "text/json", "text/x-json",
                "text/plain", "application/octet-stream"});
        startActivityForResult(i, 1);
    }

    private void exportTxt() {
        if (results.isEmpty()) {
            toast(L.t("还没有总结结果，请先开始总结"));
            return;
        }
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        startActivityForResult(i, 4);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == 1) {
            uploadInfo.setText(L.t("解析中…"));
            final String fileNameShown = displayName(uri);
            lastZipUri = uri;
            lastWasZip = fileNameShown.toLowerCase().endsWith(".zip");
            new Thread(() -> {
                try {
                    boolean archive = lastWasZip;
                    final ArrayList<ZipParser.Conv> list = archive
                            ? ZipParser.parse(this, uri)
                            : ZipParser.parseFile(this, uri, fileNameShown);
                    runOnUiThread(() -> {
                        convs.clear();
                        convs.addAll(list);
                        results.clear();
                        exportCard.setVisibility(View.GONE);
                        adapter.notifyDataSetChanged();
                        emptyHint.setVisibility(convs.isEmpty() ? View.VISIBLE : View.GONE);
                        uploadInfo.setText(fileNameShown + L.t(" · 共 ") + list.size() + L.t(" 个对话"));
                        if (ZipParser.lastWarning != null) toast(ZipParser.lastWarning);
                        if (list.isEmpty()) {
                            explainEmptyZip();
                        } else if (prefs.autoAiAnalyze && !prefs.key.trim().isEmpty()) {
                            aiAnalyze();
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        uploadInfo.setText(L.t("解析失败，请重试"));
                        toast(L.t("解析失败：") + e.getMessage());
                    });
                }
            }).start();
        } else if (requestCode == 4) {
            exportToFolder(uri);
        }
    }

    /**
     * 一个对话都没解析出来时，分清三种情况再说，别只丢一句 toast：
     * 压根没有 JSON（不是聊天备份）、有 JSON 但结构不认识（可以交给 AI）、文件太大被跳过。
     */
    private void explainEmptyZip() {
        int json = ZipParser.lastJsonCount;
        if (json == 0) {
            Dlg.alert(this, L.t("这不像聊天记录"),
                    L.t("压缩包里没有找到任何 JSON 文件。AI 聊天平台的导出一般是一个 ZIP，"
                            + "里面装着 .json 的对话数据；如果你传的是图片、文档或者别的压缩包，就会是这个结果。\n\n"
                            + "请回到导出页面重新下载一份，再上传那个 ZIP。"));
            return;
        }
        if (ZipParser.pending.isEmpty()) {
            Dlg.alert(this, L.t("没读出对话内容"),
                    L.f("包里有 %d 个 JSON，但都超过了单个文件的大小上限，或者内容不是文本格式。\n\n"
                            + "如果这份导出确实很大，可以试着只导出其中一部分再上传。", json));
            return;
        }
        if (prefs.key.trim().isEmpty()) {
            Dlg.alert(this, L.t("没认出这种格式"),
                    L.f("包里有 %d 个 JSON，但没有一个符合已知的对话结构。\n\n"
                            + "配好 API Key 后可以点「AI 分析」，让它按结构骨架再判断一次；"
                            + "也有可能这份导出本来就不是聊天记录。", json));
            return;
        }
        Dlg.confirm(this, L.t("没认出这种格式"),
                L.f("包里有 %d 个 JSON，但没有一个符合已知的对话结构。\n\n"
                        + "可以让 AI 只看字段结构再判断一次（不含正文）；如果它也说不是，"
                        + "那就说明这份文件不是聊天记录。", json),
                L.t("让 AI 分析"), this::aiAnalyze);
    }

    /** 一个对话一个 txt，批量写入用户选择的文件夹（原生 DocumentsContract）。 */
    private void exportToFolder(Uri treeUri) {
        // 先拍个快照：导出期间用户可能又点了一次开始，results 会被清空重建
        final ArrayList<Result> snapshot = new ArrayList<>(results);
        new Thread(() -> {
            int ok = 0;
            int attCopied = 0;
            int attMissing = 0;
            try {
                Uri parent = DocumentsContract.buildDocumentUriUsingTree(treeUri,
                        DocumentsContract.getTreeDocumentId(treeUri));
                // 目标文件夹里已有的名字先收进来：上次导过的同名文件不该再被系统悄悄改成「(1)」
                HashSet<String> used = folderNames(treeUri);
                String prefix = fileName.getText().toString().trim();
                for (Result r : snapshot) {
                    // 一个对话一个文件，文件名直接用这个对话的名字（可在列表里长按改）
                    String base = r.title == null || r.title.trim().isEmpty()
                            ? L.t("对话总结") : r.title.trim();
                    String name = prefix.isEmpty() ? base : prefix + " - " + base;
                    name = uniqueName(used, sanitize(name) + ".txt");
                    Uri doc = DocumentsContract.createDocument(getContentResolver(), parent, "text/plain", name);
                    if (doc == null) continue;
                    OutputStream os = getContentResolver().openOutputStream(doc);
                    if (os != null) {
                        os.write(r.text.getBytes("UTF-8"));
                        os.close();
                        ok++;
                    }
                }
                // 附件：把压缩包里真有本体的文件也一并拷出来，不只是列个名字
                if (prefs.exportAttachments && lastWasZip && lastZipUri != null && !results.isEmpty()) {
                    int[] res = exportAttachments(parent, used, snapshot);
                    attCopied = res[0];
                    attMissing = res[1];
                }
            } catch (Exception e) {
                runOnUiThread(() -> toast(L.t("导出出错：") + e.getMessage()));
            }
            final int done = ok;
            final int att = attCopied;
            final int miss = attMissing;
            runOnUiThread(() -> {
                String msg;
                if (att > 0 && miss > 0) {
                    msg = L.f("已导出 %d 个 TXT 文件，附件 %d 个；另有 %d 个附件只有文件名（压缩包里没有文件本体）",
                            done, att, miss);
                } else if (att > 0) {
                    msg = L.f("已导出 %d 个 TXT 文件，附件 %d 个", done, att);
                } else if (miss > 0) {
                    msg = L.f("已导出 %d 个 TXT 文件；另有 %d 个附件只有文件名（压缩包里没有文件本体）",
                            done, miss);
                } else {
                    msg = L.f("已导出 %d 个 TXT 文件", done);
                }
                toast(msg);
            });
        }).start();
    }

    /**
     * 把对话里发过的附件真正导出来。
     *
     * <p>对话记录里只留了文件名，文件本身要回压缩包里找：先收集所有要的名字，
     * 二次扫描压缩包把命中的条目解到缓存，再按对话逐个复制到用户选的文件夹。
     *
     * @return {成功复制的个数, 只有名字找不到本体的个数}
     */
    private int[] exportAttachments(Uri parent, HashSet<String> used, ArrayList<Result> snapshot) {
        LinkedHashMap<Result, ArrayList<ZipParser.Att>> perConv = new LinkedHashMap<>();
        HashSet<String> wanted = new HashSet<>();
        for (Result r : snapshot) {
            if (r.src == null) continue;
            ArrayList<ZipParser.Att> list = ZipParser.attachmentList(r.src.text);
            if (list.isEmpty()) continue;
            perConv.put(r, list);
            for (ZipParser.Att a : list) {
                if (!a.placeholder && a.name != null && !a.name.trim().isEmpty()) {
                    wanted.add(a.name.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        if (perConv.isEmpty()) return new int[]{0, 0};

        File tmp = new File(getCacheDir(), "atts");
        deleteTree(tmp);
        tmp.mkdirs();
        if (!wanted.isEmpty()) {
            try {
                ZipParser.extractMatchedFiles(this, lastZipUri, wanted, tmp);
            } catch (Exception ignored) {
            }
        }

        int copied = 0;
        int missing = 0;
        File[] files = tmp.listFiles();
        for (Result r : snapshot) {
            ArrayList<ZipParser.Att> list = perConv.get(r);
            if (list == null) continue;
            for (ZipParser.Att a : list) {
                if (a.placeholder || a.name == null || a.name.trim().isEmpty()) {
                    missing++;
                    continue;
                }
                File src = findFile(files, a.name.trim());
                if (src == null) {
                    missing++;
                    continue;
                }
                String name = uniqueName(used, attachName(r.title, a));
                Uri doc;
                try {
                    doc = DocumentsContract.createDocument(
                            getContentResolver(), parent, mimeOf(name), name);
                } catch (Exception e) {
                    missing++;
                    continue;
                }
                if (doc == null) {
                    missing++;
                    continue;
                }
                OutputStream os = null;
                FileInputStream fis = null;
                try {
                    os = getContentResolver().openOutputStream(doc);
                    if (os == null) {
                        missing++;
                        continue;
                    }
                    fis = new FileInputStream(src);
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = fis.read(buf)) != -1) os.write(buf, 0, n);
                    copied++;
                } catch (Exception e) {
                    missing++;
                } finally {
                    try {
                        if (fis != null) fis.close();
                    } catch (Exception ignored) {
                    }
                    try {
                        if (os != null) os.close();
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        deleteTree(tmp);
        return new int[]{copied, missing};
    }

    /** 目标文件夹里已有的文件名（小写）。用于避免重名文件被系统自动改成「(1)」而用户不知道。 */
    private HashSet<String> folderNames(Uri treeUri) {
        HashSet<String> set = new HashSet<>();
        try {
            String parentId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId);
            try (Cursor c = getContentResolver().query(children,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null)) {
                while (c != null && c.moveToNext()) {
                    String n = c.getString(0);
                    if (n != null && !n.trim().isEmpty()) {
                        set.add(n.trim().toLowerCase(Locale.ROOT));
                    }
                }
            }
        } catch (Exception ignored) {
            // 少数文件提供方不支持查询子项，退回「只在本次导出内去重」
        }
        return set;
    }

    /** 重名就加 (2)、(3)……并在本次导出里继续占位，两个同名对话也不会互相覆盖。 */
    private static String uniqueName(HashSet<String> used, String name) {
        if (used == null || name == null || name.isEmpty()) return name;
        if (used.add(name.toLowerCase(Locale.ROOT))) return name;
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; i < 1000; i++) {
            String cand = stem + " (" + i + ")" + ext;
            if (used.add(cand.toLowerCase(Locale.ROOT))) return cand;
        }
        return name;
    }

    /** 在解出来的文件里按文件名找（忽略大小写）。 */
    private static File findFile(File[] files, String name) {
        if (files == null) return null;
        for (File f : files) {
            if (f.isFile() && f.getName().equalsIgnoreCase(name)) return f;
        }
        return null;
    }

    /** 附件文件名：附件-对话名-第N轮-原文件名，长度可控，扩展名保留。 */
    private static String attachName(String convTitle, ZipParser.Att a) {
        String conv = convTitle == null || convTitle.trim().isEmpty()
                ? L.t("对话总结") : convTitle.trim();
        String prefix = "附件-" + conv + "-" + a.turn + "轮-";
        String body = a.name.trim();
        int max = 100;
        if (prefix.length() + body.length() > max) {
            int keep = Math.max(16, max - prefix.length());
            int dot = body.lastIndexOf('.');
            String ext = "";
            String stem = body;
            if (dot > 0 && body.length() - dot <= 8) {
                ext = body.substring(dot);
                stem = body.substring(0, dot);
            }
            if (stem.length() > Math.max(4, keep - ext.length())) {
                stem = stem.substring(0, Math.max(4, keep - ext.length()));
            }
            body = stem + ext;
        }
        return sanitize(prefix + body, 140);
    }

    private static String mimeOf(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".pdf")) return "application/pdf";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".gif")) return "image/gif";
        if (n.endsWith(".webp")) return "image/webp";
        if (n.endsWith(".txt") || n.endsWith(".md")) return "text/plain";
        if (n.endsWith(".csv")) return "text/csv";
        if (n.endsWith(".json")) return "application/json";
        if (n.endsWith(".zip")) return "application/zip";
        if (n.endsWith(".docx")) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        if (n.endsWith(".xlsx")) return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        if (n.endsWith(".pptx")) return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
        if (n.endsWith(".mp3")) return "audio/mpeg";
        if (n.endsWith(".mp4")) return "video/mp4";
        return "application/octet-stream";
    }

    private static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) deleteTree(k);
        }
        f.delete();
    }

    private static String sanitize(String s) {
        return sanitize(s, 60);
    }

    /** 控制字符和换行也要清掉：某些文件管理器遇到就建不出文件。 */
    private static String sanitize(String s, int max) {
        String t = s == null ? "" : s;
        t = t.replaceAll("\\p{Cntrl}", " ");
        t = t.replaceAll("[\\\\/:*?\"<>|]", "_");
        t = t.replaceAll("\\s+", " ").trim();
        while (t.startsWith(".")) t = t.substring(1);
        if (t.length() > max) t = t.substring(0, max).trim();
        return t.isEmpty() ? L.t("对话总结") : t;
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

    // ---------------- AI 分析 zip 结构 ----------------

    private void aiAnalyze() {
        if (convs.isEmpty() && ZipParser.pending.isEmpty()) {
            toast(L.t("请先上传 ZIP 文件"));
            return;
        }
        if (prefs.key.trim().isEmpty()) {
            toast(L.t("请先在高级设置中配置 API Key"));
            startActivity(new Intent(this, SettingsActivity.class));
            return;
        }
        aiBtn.setEnabled(false);
        Summarizer.CANCELLED = false;
        progressText.setVisibility(View.VISIBLE);
        progressText.setText(L.t("AI 正在分析 zip 结构…"));
        new Thread(() -> {
            try {
                // 发结构骨架而不是原文开头：JSON 的前 1200 字通常全是 id 和元数据，
                // 骨架能直接看出「有没有消息数组、字段叫什么」，也顺带避免了把正文发出去。
                StringBuilder sample = new StringBuilder();
                for (ZipParser.Conv c : convs) {
                    if (sample.length() > 16000) break;
                    sample.append(L.t("文件：")).append(c.fileName).append("\n")
                            .append(L.t("大小：")).append(ZipParser.fmtSize(c.size)).append("\n")
                            .append(L.t("本地判断：是对话\n结构骨架：\n"))
                            .append(Inspector.skeleton(c.text, 700)).append("\n\n");
                }
                for (ZipParser.Pending pd : ZipParser.pending) {
                    if (sample.length() > 22000) break;
                    sample.append(L.t("文件：")).append(pd.fileName).append("\n")
                            .append(L.t("大小：")).append(ZipParser.fmtSize(pd.size)).append("\n")
                            .append(L.t("本地判断：未识别\n结构骨架：\n"))
                            .append(Inspector.skeleton(pd.json, 700)).append("\n\n");
                }
                String resp = Summarizer.analyzeStructure(prefs, sample.toString());
                int a = resp.indexOf('['), b = resp.lastIndexOf(']');
                if (a < 0 || b <= a) throw new Exception(L.t("AI 返回格式无法识别"));
                JSONArray arr = new JSONArray(resp.substring(a, b + 1));
                HashMap<String, JSONObject> map = new HashMap<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null) map.put(o.optString("file"), o);
                }

                // 1) 已识别的：按 AI 的结论剔除元数据、换成更好的标题
                Iterator<ZipParser.Conv> it = convs.iterator();
                while (it.hasNext()) {
                    ZipParser.Conv c = it.next();
                    JSONObject o = map.get(c.fileName);
                    if (o == null) continue;
                    String kind = o.optString("kind", "");
                    boolean conv = o.has("is_conversation")
                            ? o.optBoolean("is_conversation", true)
                            : !"metadata".equals(kind);
                    if (!conv) {
                        it.remove();
                    } else {
                        String t = o.optString("title").trim();
                        if (!t.isEmpty()) c.title = t;
                    }
                }

                // 2) 本地没认出来的：AI 说是对话，就再拆一次；拆不动就整份收下由总结时再试
                int rescued = 0, unreadable = 0;
                for (ZipParser.Pending pd : ZipParser.pending) {
                    JSONObject o = map.get(pd.fileName);
                    if (o == null || !o.optBoolean("is_conversation", false)) continue;
                    java.util.List<Generic.Piece> pieces = Generic.split(pd.json, pd.fileName);
                    if (!pieces.isEmpty()) {
                        for (Generic.Piece pc : pieces) {
                            ZipParser.Conv c = new ZipParser.Conv();
                            c.fileName = pd.fileName;
                            c.text = pc.json;
                            try {
                                c.size = pc.json.getBytes("UTF-8").length;
                            } catch (Exception ignored) {
                                c.size = pc.json.length();
                            }
                            String t = o.optString("title").trim();
                            c.title = t.isEmpty()
                                    ? (pc.title == null ? pd.fileName : pc.title) : t;
                            convs.add(c);
                            rescued++;
                        }
                    } else {
                        String probe = ZipParser.extractDialogue(pd.json, 4000, false);
                        if (probe == null || probe.trim().isEmpty()) {
                            unreadable++;
                            continue;
                        }
                        ZipParser.Conv c = new ZipParser.Conv();
                        c.fileName = pd.fileName;
                        c.text = pd.json;
                        c.size = pd.size;
                        String t = o.optString("title").trim();
                        c.title = t.isEmpty() ? pd.fileName : t;
                        convs.add(c);
                        rescued++;
                    }
                }

                final int fRescued = rescued, fUnreadable = unreadable;
                runOnUiThread(() -> {
                    adapter.notifyDataSetChanged();
                    emptyHint.setVisibility(convs.isEmpty() ? View.VISIBLE : View.GONE);
                    aiBtn.setEnabled(true);
                    String msg = L.f("AI 分析完成，共 %d 个对话", convs.size());
                    if (fRescued > 0) msg += L.f("，补回 %d 个", fRescued);
                    if (fUnreadable > 0) msg += L.f("，%d 个认出来但读不出内容", fUnreadable);
                    progressText.setText(msg);
                    toast(msg);
                    if (convs.isEmpty()) {
                        Dlg.alert(MainActivity.this, L.t("这不像聊天记录"),
                                L.t("ZIP 里的 JSON 没有对话结构：既没有消息数组，也没有带角色和正文的消息树。"
                                        + "可能是账号设置、模型列表之类的导出，或者根本不是聊天平台的备份。\n\n"
                                        + "换一个导出文件再试一次吧。"));
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    aiBtn.setEnabled(true);
                    progressText.setText(L.t("AI 分析失败：") + e.getMessage());
                });
            }
        }).start();
    }

    // ---------------- 总结流程 ----------------

    private void toggleAll() {
        boolean all = true;
        for (ZipParser.Conv c : convs) if (!c.selected) all = false;
        for (ZipParser.Conv c : convs) c.selected = !all;
        adapter.notifyDataSetChanged();
    }

    /** 列表与导出用的名字：用户改过就用他改的，否则用解析出的标题。 */
    private String displayTitle(ZipParser.Conv c) {
        String custom = prefs.customTitle(c.fileName, c.origTitle);
        return custom != null ? custom : c.title;
    }

    /** 长按对话行 → 重命名；只影响显示和导出文件名。 */
    private void renameConv(ZipParser.Conv c) {
        final EditText input = Ui.input(this, L.t("对话名"), p.bg, p.textPrimary, p.textSecondary);
        input.setText(displayTitle(c));
        input.setSelection(input.getText().length());

        LinearLayout box = Dlg.shell(this, p);
        box.addView(Dlg.heading(this, p, L.t("重命名对话"),
                L.t("只改列表显示和导出的文件名，不影响总结内容。留空可恢复原标题。")));
        box.addView(input, Ui.margins(0, Ui.dp(this, 14), 0, 0));

        final android.app.Dialog d = new android.app.Dialog(this);
        LinearLayout bar2 = Dlg.buttonBar(this, p);
        bar2.addView(Dlg.flatButton(this, p, L.t("取消"), p.textSecondary, false, d::dismiss));
        bar2.addView(Dlg.flatButton(this, p, L.t("确定"), p.primary, true, () -> {
            prefs.setCustomTitle(c.fileName, c.origTitle, input.getText().toString().trim());
            prefs.save(this);
            adapter.notifyDataSetChanged();
            d.dismiss();
        }));
        box.addView(bar2);
        d.setContentView(box, new ViewGroup.LayoutParams(-1, -2));
        Dlg.showSized(this, d);
    }

    private void startSummary() {
        final ArrayList<ZipParser.Conv> sel = new ArrayList<>();
        for (ZipParser.Conv c : convs) if (c.selected) sel.add(c);
        if (sel.isEmpty()) {
            toast(L.t("请先勾选要总结的对话"));
            return;
        }
        if (prefs.key.trim().isEmpty()) {
            toast(L.t("请先在高级设置中配置 API Key"));
            startActivity(new Intent(this, SettingsActivity.class));
            return;
        }
        summaryRunning = true;
        stopRequested = false;
        Summarizer.CANCELLED = false;
        skippedSegCount = 0;
        partialSkipCount = 0;
        runKeys.clear();
        startBtn.setEnabled(false);
        startBtn.setVisibility(View.GONE);
        aiBtn.setEnabled(false);
        stopBtn.setEnabled(true);
        stopBtn.setText(L.t("停止总结"));
        stopBtn.setVisibility(View.VISIBLE);
        results.clear();
        exportCard.setVisibility(View.GONE);
        bar.setVisibility(View.VISIBLE);
        bar.setMax(sel.size());
        bar.setProgress(0);
        stageBar.setVisibility(View.GONE);
        stageText.setVisibility(View.GONE);
        buildConvProgress(sel);
        progressText.setVisibility(View.VISIBLE);
        progressText.setText(prefs.keepAlive
                ? L.t("准备总结 · 后台保活已开启，建议保持 App 在前台")
                : L.t("准备总结 · 建议保持 App 在前台并连接稳定网络"));

        // 总结时保持屏幕常亮；开启后台保活后再加一层前台服务与唤醒锁。
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (prefs.keepAlive) {
            try {
                SummaryKeepAliveService.start(this);
            } catch (Exception e) {
                toast(L.t("后台保活启动失败，请保持前台运行"));
            }
        }

        new Thread(() -> {
            int failed = 0;
            boolean networkAborted = false;
            boolean stopped = false;
            String lastError = "";
            for (int i = 0; i < sel.size(); i++) {
                if (stopRequested) {
                    stopped = true;
                    break;
                }
                ZipParser.Conv c = sel.get(i);
                final int idx = i;
                final String dname = displayTitle(c);
                runOnUiThread(() -> {
                    progressText.setText(L.t("正在总结 (") + (idx + 1) + "/" + sel.size() + ") " + dname);
                    setConvProgressNow(idx, dname + L.t(" · 进行中"), 0);
                });
                try {
                    String out = summarizeOne(c, idx, sel.size());
                    Result rr = new Result(dname, out);
                    rr.src = c;
                    results.add(rr);
                    runOnUiThread(() -> setConvProgressNow(idx, dname + L.t(" · 已完成"), 100));
                } catch (StopRequested e) {
                    stopped = true;
                    runOnUiThread(() -> setConvProgressNow(idx, dname + L.t(" · 已停止"), 0));
                    break;
                } catch (Exception e) {
                    // 停止时正在跑的请求会被取消，这里抛的是普通异常，别记成失败
                    if (stopRequested) {
                        stopped = true;
                        runOnUiThread(() -> setConvProgressNow(idx, dname + L.t(" · 已停止"), 0));
                        break;
                    }
                    failed++;
                    lastError = e.getMessage() == null ? L.t("未知错误") : e.getMessage();
                    final String shownError = lastError;
                    runOnUiThread(() -> {
                        progressText.setText(L.t("总结失败 (") + (idx + 1) + "/" + sel.size() + ") "
                                + dname + "：" + shownError);
                        setConvProgressNow(idx, dname + L.t(" · 失败"), 0);
                    });
                    if (Summarizer.isNetworkFailure(e)) {
                        networkAborted = true;
                        runOnUiThread(() -> bar.setProgress(idx + 1));
                        break;
                    }
                }
                final int done = i + 1;
                runOnUiThread(() -> bar.setProgress(done));
            }
            final int failedCount = failed;
            final boolean netAbort = networkAborted;
            final boolean wasStopped = stopped;
            final String error = lastError;
            final int okCount = results.size();
            runOnUiThread(() -> finishSummaryUi(okCount, failedCount, netAbort, error, wasStopped));
        }).start();
    }

    private void finishSummaryUi(int okCount, int failedCount, boolean networkAborted,
                                 String error, boolean stopped) {
        if (activityGone) return;
        summaryRunning = false;
        stopRequested = false;
        Summarizer.CANCELLED = false;
        startBtn.setEnabled(true);
        startBtn.setVisibility(View.VISIBLE);
        stopBtn.setVisibility(View.GONE);
        stopBtn.setEnabled(true);
        aiBtn.setEnabled(true);
        bar.setVisibility(View.GONE);
        stageBar.setVisibility(View.GONE);
        stageText.setVisibility(View.GONE);
        convProgBox.setVisibility(View.GONE);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        SummaryKeepAliveService.stop(this);
        // 有产出才亮出导出区；一个都没成，就别让人对着空输入框发愣
        exportCard.setVisibility(okCount > 0 ? View.VISIBLE : View.GONE);

        String downgrade = Summarizer.lastDowngrade;
        Summarizer.lastDowngrade = null;
        String searchNote = Summarizer.lastSearchNote;
        Summarizer.lastSearchNote = null;
        String extra = "";
        if (downgrade != null) extra += "\n" + downgrade;
        if (searchNote != null) extra += "\n" + searchNote;
        if (skippedSegCount > 0) {
            extra += "\n" + L.f("有 %d 段被服务商内容审核拦截，已跳过这几段、其余内容照常保留。",
                    skippedSegCount);
        }
        if (partialSkipCount > 0) {
            extra += "\n" + L.f("有 %d 段里有小块被拦截，已只跳过那几小块、同段其余内容保留。",
                    partialSkipCount);
        }

        if (stopped) {
            // 「停止」就该停干净：丢掉本轮分段缓存，下次点开始是全新一轮，不接上次的进度
            clearRunProgress();
            progressText.setText(L.f(
                    "已停止：完成 %d 个对话。本次分段进度已丢弃，再次开始会从头重新总结", okCount) + extra);
            toast(L.t("已停止"));
            return;
        }
        if (failedCount == 0) {
            progressText.setText(L.t("总结完成，共 ") + okCount + L.t(" 个文件，可在下方导出") + extra);
            toast(L.t("总结完成"));
            return;
        }
        if (networkAborted) {
            progressText.setText(L.t("网络中断，已完成 ") + okCount + L.t(" 个，失败 ") + failedCount
                    + L.t(" 个。已成功的段落会保留，网络恢复后再次点击开始可续跑。\n") + error + extra);
            toast(L.t("网络中断，已完成进度已保留"));
        } else {
            progressText.setText(L.t("总结结束：成功 ") + okCount + L.t(" 个，失败 ") + failedCount
                    + L.t(" 个。失败内容未加入导出。\n") + error + extra);
            toast(L.t("部分对话总结失败，请查看错误信息"));
        }
    }

    /** 用户点了停止：立刻中断，不再保留续跑进度。 */
    private void requestStop() {
        if (!summaryRunning) return;
        stopRequested = true;
        // 真正掐断在途请求，并让退避等待立刻返回，而不是等读超时
        Summarizer.CANCELLED = true;
        Summarizer.cancelActive();
        stopBtn.setEnabled(false);
        stopBtn.setText(L.t("正在停止…"));
        progressText.setText(L.t("正在停止：立即中断当前请求，本次进度不保留"));
    }

    /** 为每个待总结的对话建一行：名字 + 状态 + 自己的进度条。 */
    private void buildConvProgress(ArrayList<ZipParser.Conv> sel) {
        convLabels.clear();
        convBars.clear();
        convProgBox.removeAllViews();
        convProgBox.setVisibility(View.VISIBLE);
        for (int i = 0; i < sel.size(); i++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);

            TextView tv = Ui.text(this, displayTitle(sel.get(i)) + L.t(" · 等待中"), 12, p.textSecondary);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(tv);

            WaveProgress pb = new WaveProgress(this);
            pb.setMax(100);
            pb.setColors(p.primary, Theme.withAlpha(p.primary, 0x22));
            pb.setProgress(0, false);
            row.addView(pb, Ui.margins(0, Ui.dp(this, 6), 0, 0));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = Ui.dp(this, 10);
            convProgBox.addView(row, lp);
            convLabels.add(tv);
            convBars.add(pb);
        }
    }

    /** 必须在主线程调用。 */
    private void setConvProgressNow(int i, String label, int pct) {
        if (i < 0 || i >= convBars.size()) return;
        convBars.get(i).setProgress(Math.max(0, Math.min(100, pct)), true);
        convLabels.get(i).setText(label);
    }

    private void setConvProgress(int i, String label, int pct) {
        runOnUiThread(() -> setConvProgressNow(i, label, pct));
    }

    /** 用户主动停止时抛出，与失败区分开，不计入失败数。 */
    static class StopRequested extends Exception {
        StopRequested() {
            super("stopped by user");
        }
    }

    /** 阶段进度：一次只显示一个阶段，格式 xx%（xx/50）。 */
    private void stage(String label, int done, int total) {
        if (total <= 0) return;
        final int d = Math.max(0, Math.min(done, total));
        final int t = total;
        runOnUiThread(() -> {
            stageBar.setVisibility(View.VISIBLE);
            stageText.setVisibility(View.VISIBLE);
            stageBar.setMax(t);
            stageBar.setProgress(d);
            int pct = Math.round(d * 100f / t);
            stageText.setText(label + "  " + pct + "%（" + d + "/" + t + "）");
        });
    }

    /** 单个对话：消息树选择 → 分段/合并总结 → 可选风格与用户信息迁移区块。 */
    /** 搜索用的查询词：标题够用就用标题，太短就补一段正文开头，避免只搜到「对话 1」。 */
    private String webQuery(String dname, String dialogue) {
        String title = dname == null ? "" : dname.trim();
        String body = dialogue == null ? "" : dialogue.replaceAll("\\s+", " ").trim();
        if (title.length() >= 6) return title;
        String head = body.length() > 100 ? body.substring(0, 100) : body;
        return (title.isEmpty() ? "" : title + " ") + head;
    }

    /** 一段的总结结果：skipped = 服务商连补救请求也拒绝，只能放弃这一段。 */
    private static class SegResult {
        final String text;
        final boolean skipped;

        SegResult(String text, boolean skipped) {
            this.text = text;
            this.skipped = skipped;
        }
    }

    /**
     * 单段总结：正常请求 → 发现整段拒答 → 换「跳过敏感句、保留其余」再试一次 →
     * 还是不行就拆成小块逐块抢救，只放弃真正过不去的那一小块。
     */
    private SegResult summarizeSegment(String body, int j, int n) throws Exception {
        String normal = Summarizer.taggedRequest(L.t("对话总结"), "segment", j, n,
                Summarizer.detailChars(prefs, prefs.perSegChars), "dialogue", body,
                Summarizer.summaryTags(prefs, false));
        try {
            String r = Summarizer.chat(prefs, normal, retryListener);
            if (!Summarizer.looksRefused(r)) return new SegResult(r, false);
        } catch (Exception e) {
            if (!Summarizer.isModerationBlock(e)) throw e;
        }
        SegResult salvaged = salvageSegment(body, j, n);
        if (!salvaged.skipped) return salvaged;
        return salvageByTurn(body, j, n);
    }

    /** 被拒后的第二次尝试：把「整段丢弃」降级为「跳过几句」，其余照写。 */
    private SegResult salvageSegment(String body, int j, int n) throws Exception {
        if (stopRequested) throw new StopRequested();
        runOnUiThread(() -> progressText.setText(
                L.t("第 ") + (j + 1) + "/" + n
                        + L.t(" 段被拒答，改为跳过敏感句、保留其余内容重试…")));
        String payload = Summarizer.taggedRequest(L.t("对话总结"), "segment_salvage", j, n,
                Summarizer.detailChars(prefs, prefs.perSegChars), "dialogue", body,
                Summarizer.summaryTags(prefs, false) + "\n" + Summarizer.salvageTag());
        try {
            String r = Summarizer.chat(prefs, payload, retryListener);
            if (!Summarizer.looksRefused(r)) return new SegResult(r, false);
        } catch (Exception e) {
            if (!Summarizer.isModerationBlock(e)) throw e;
        }
        return new SegResult("", true);
    }

    /**
     * 段被整段拒绝后的最后手段：按「轮」切开，逐轮抢救。
     * 一桌人吃饭，只有一个闹事，就只把这个人请出去；其余人照常吃完、照常结算，
     * 不能因为一处越界就把整桌菜都倒了。
     */
    private SegResult salvageByTurn(String body, int j, int n) throws Exception {
        if (stopRequested) throw new StopRequested();
        if (salvageBudget <= 0) return new SegResult("", true);

        ArrayList<String> turns = splitTurns(body);
        boolean byTurn = turns.size() >= 2;
        // 没有「用户：/AI：」标记的纯文本，按长度切成 4 份当作轮次，粒度仍然远小于整段
        if (!byTurn) turns = splitText(body, 4);
        if (turns.size() <= 1) return new SegResult("", true);

        StringBuilder kept = new StringBuilder();
        ArrayList<Integer> lost = new ArrayList<>();
        for (int k = 0; k < turns.size(); k++) {
            if (stopRequested) throw new StopRequested();
            if (salvageBudget <= 0) {
                for (int rest = k; rest < turns.size(); rest++) lost.add(rest + 1);
                break;
            }
            SegResult r = salvagePiece(turns.get(k), j, n, k, turns.size());
            if (r.skipped) {
                lost.add(k + 1);
                continue;
            }
            if (kept.length() > 0) kept.append("\n\n");
            kept.append(r.text.trim());
        }
        if (kept.length() == 0) return new SegResult("", true);

        String text = kept.toString();
        if (!lost.isEmpty()) {
            text += "\n\n" + L.f("【本段跳过】第 %s 轮没能总结，其余内容已完整保留。", rangeText(lost));
            partialSkipCount++;
        }
        return new SegResult(text, false);
    }

    /**
     * 抢救一轮：整轮先试一次；整轮都被拒，再拆到句子组，只丢真正过不去的那几句。
     * 每次请求都从预算里扣一次，避免在极端内容上无限重试、白白花钱。
     */
    private SegResult salvagePiece(String unit, int j, int n, int k, int m) throws Exception {
        if (salvageBudget <= 0) return new SegResult("", true);
        salvageBudget--;
        SegResult r = summarizePiece(unit, j, n, k, m);
        if (!r.skipped) return r;

        // 这一轮篇幅不小：按句子重新分组，坏的那一组才丢，好的照常写
        if (salvageBudget <= 0 || unit.length() < 400) return new SegResult("", true);
        ArrayList<String> groups = splitSentences(unit, 900);
        // 整轮没有标点（比如大段代码、连续引用）：退化成按长度均分，至少别丢整轮
        if (groups.size() < 2 && unit.length() > 1200) {
            groups = splitText(unit, Math.min(8, Math.max(2, unit.length() / 900)));
        }
        if (groups.size() < 2) return new SegResult("", true);

        StringBuilder kept = new StringBuilder();
        int lost = 0;
        for (int i = 0; i < groups.size(); i++) {
            if (stopRequested) throw new StopRequested();
            if (salvageBudget <= 0) {
                lost += groups.size() - i;
                break;
            }
            salvageBudget--;
            SegResult piece = summarizePiece(groups.get(i), j, n, k, m);
            if (piece.skipped) {
                lost++;
                continue;
            }
            if (kept.length() > 0) kept.append("\n");
            kept.append(piece.text.trim());
        }
        if (kept.length() == 0) return new SegResult("", true);
        String text = kept.toString();
        if (lost > 0) {
            text += "\n" + L.f("（本轮另有 %d 处无法归纳，其余内容已保留）", lost);
            partialSkipCount++;
        }
        return new SegResult(text, false);
    }

    /** 抢救时的一次小块请求：直接带上「跳过读不了的，其余照写」的指令，省掉一轮试探。 */
    private SegResult summarizePiece(String body, int j, int n, int k, int m) throws Exception {
        String chunk = "<chunk_policy index=\"" + (k + 1) + "\" total=\"" + m + "\">"
                + "这是同一段对话里的第 " + (k + 1) + "/" + m + " 轮（或片段），只归纳这一部分；"
                + "照常写清这里发生了什么、说了什么，不要写成整段或整份总结的开头、结尾，也不要写「接着聊」；"
                + "这一部分里个别句子处理不了就跳过那几句，剩下的照常写完。</chunk_policy>";
        String payload = Summarizer.taggedRequest(L.t("对话总结"), "segment_chunk", j, n,
                Summarizer.detailChars(prefs, prefs.perSegChars), "dialogue", body,
                Summarizer.summaryTags(prefs, false) + "\n" + Summarizer.salvageTag() + "\n" + chunk);
        try {
            String r = Summarizer.chat(prefs, payload, retryListener);
            if (!Summarizer.looksRefused(r)) return new SegResult(r, false);
        } catch (Exception e) {
            if (!Summarizer.isModerationBlock(e)) throw e;
        }
        return new SegResult("", true);
    }

    /** 按「用户：/AI：」切轮次；这是对话里最自然的边界，也是丢内容时最小的单位。 */
    private static ArrayList<String> splitTurns(String body) {
        ArrayList<String> out = new ArrayList<>();
        if (body == null || body.isEmpty()) return out;
        StringBuilder cur = new StringBuilder();
        for (String line : body.split("\n", -1)) {
            String t = line.trim();
            boolean start = t.startsWith("用户：") || t.startsWith("AI：")
                    || t.startsWith("USER：") || t.startsWith("USER:") || t.startsWith("Assistant:");
            if (start && cur.length() > 0) {
                out.add(cur.toString());
                cur.setLength(0);
            }
            cur.append(line).append("\n");
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    /** 按句末标点分组，每组不超过 maxChars；用于把一轮再拆细，只丢坏的那几句。 */
    private static ArrayList<String> splitSentences(String s, int maxChars) {
        ArrayList<String> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        StringBuilder cur = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            int end = i;
            while (end < s.length()) {
                char c = s.charAt(end);
                if (c == '。' || c == '！' || c == '？' || c == '!' || c == '?' || c == '；' || c == ';' || c == '\n') {
                    end++;
                    break;
                }
                end++;
            }
            String piece = s.substring(i, end);
            if (cur.length() > 0 && cur.length() + piece.length() > maxChars) {
                out.add(cur.toString());
                cur.setLength(0);
            }
            cur.append(piece);
            i = end;
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    /** 单段（未分段）对话的补救请求；仍失败返回 null，由调用方给出可操作的提示。 */
    private String salvageSingle(String payload, String dname, int idx, int total) throws Exception {
        if (stopRequested) throw new StopRequested();
        runOnUiThread(() -> progressText.setText(
                L.t("正在总结 (") + (idx + 1) + "/" + total + ") " + dname
                        + L.t(" · 被拒答，改为跳过敏感句、保留其余内容重试…")));
        // 补救标签放进 <request> 内部，和正常请求保持同一种结构
        String retry = payload.contains("</request>")
                ? payload.replace("</request>", Summarizer.salvageTag() + "\n</request>")
                : payload + "\n" + Summarizer.salvageTag();
        try {
            String r = Summarizer.chat(prefs, retry, retryListener);
            if (!Summarizer.looksRefused(r)) return r;
        } catch (Exception e) {
            if (!Summarizer.isModerationBlock(e)) throw e;
        }
        return null;
    }

    /** 被整段跳过的占位文本：让导出文件里能看出来这里缺了一段，而不是凭空少一截。 */
    private String skippedPlaceholder(int j, int n) {
        return L.f("【第 %d/%d 段】该段被服务商内容审核拦截，已跳过；其余段落不受影响。", j + 1, n);
    }

    private String summarizeOne(ZipParser.Conv c, int idx, int total) throws Exception {
        final String dname = displayTitle(c);
        // 分段策略：超过 1MB 强制分段（默认 5 段）；没超过就一次读完，不再硬切
        boolean big = c.size > 1024 * 1024;
        int n = (big && prefs.segmentEnabled) ? Math.max(2, Math.min(100, prefs.segments)) : 1;

        String dialogue = ZipParser.extractDialogue(c.text, big ? 2000000 : 400000,
                prefs.includeHistory, prefs.summarizeThink);

        // 安全网：不分段但正文实在太长时，硬塞进一次请求会直接爆上下文，退回自动分段
        if (n == 1 && dialogue.length() > 150000) {
            n = Math.min(6, Math.max(2, dialogue.length() / 50000 + 1));
        }

        // 短对话自动减少段数，避免硬切导致内容重复
        if (n > 1) {
            int auto = Math.max(1, dialogue.length() / 4000 + 1);
            n = Math.min(n, auto);
        }

        // 自建搜索通道：整篇只搜一次，结果作为事实参考塞进提示词；分段阶段不重复搜
        String webCtx = "";
        if (prefs.webSearch && prefs.searchMode == 1) {
            if (stopRequested) throw new StopRequested();
            stage(L.t("联网搜索"), 0, 1);
            setConvProgress(idx, dname + " · " + L.t("联网搜索"), 8);
            webCtx = Summarizer.searchWeb(prefs, webQuery(dname, dialogue));
            stage(L.t("联网搜索"), 1, 1);
        }

        if (n <= 1) {
            if (stopRequested) throw new StopRequested();
            stage(L.t("总结"), 0, 1);
            setConvProgress(idx, dname + " · " + L.t("单段总结"), 10);
            String payload = Summarizer.taggedRequest(L.t("对话总结"), "single", 0, 1,
                    Summarizer.detailChars(prefs, prefs.perSegChars), "dialogue", dialogue,
                    Summarizer.summaryTags(prefs));
            if (!webCtx.isEmpty()) payload = webCtx + "\n\n" + payload;
            String base;
            try {
                base = Summarizer.chat(prefs, payload, retryListener);
                if (Summarizer.looksRefused(base)) {
                    base = salvageSingle(payload, dname, idx, total);
                }
            } catch (Exception e) {
                if (!Summarizer.isModerationBlock(e)) throw e;
                base = salvageSingle(payload, dname, idx, total);
            }
            if (base == null) {
                // 整段被拒也不立刻判死刑：拆成小块，能救回多少算多少
                SegResult sr = salvageByTurn(dialogue, 0, 1);
                if (sr.skipped) {
                    skippedSegCount++;
                    throw new Exception(L.t("服务商拒绝了这段内容，即使拆成小块也没能完成总结。"
                            + "可以开启「内容宽松模式」、换一个审核更宽的模型，或把这段拆开单独总结。"));
                }
                base = sr.text;
            }
            stage(L.t("总结"), 1, 1);
            setConvProgress(idx, dname + " · " + L.t("单段总结"), 90);
            return appendExtras(c, base, idx, total);
        }

        ArrayList<String> parts = splitText(dialogue, n);
        String cacheKey = summaryKey(c);
        ArrayList<String> cached = partialSegments.get(cacheKey);
        int cachedCount = cached == null ? 0 : cached.size();
        if (cachedCount > 0) {
            runOnUiThread(() -> progressText.setText(
                    L.t("检测到上次未完成的进度，复用已完成 ") + cachedCount + L.t(" 段，继续总结 ")
                            + dname));
        }

        ArrayList<String> summaries = new ArrayList<>();
        // 被服务商彻底拒掉的段：不抛异常、不连累整份，只记下来在结果里标注
        ArrayList<Integer> skipped = new ArrayList<>();
        for (int j = 0; j < parts.size(); j++) {
            if (stopRequested) throw new StopRequested();
            String r = cached != null && j < cached.size() ? cached.get(j) : null;
            final int segTotal = parts.size();
            stage(L.t("分段总结"), j, segTotal);
            setConvProgress(idx, dname + " · " + L.t("第 ") + (j + 1) + "/" + segTotal + L.t(" 段"),
                    (j * 80) / Math.max(1, segTotal));
            if (r == null || r.trim().isEmpty()) {
                final int segIdx = j;
                runOnUiThread(() -> progressText.setText(
                        L.t("正在总结 (") + (idx + 1) + "/" + total + ") " + dname
                                + L.t(" · 第 ") + (segIdx + 1) + "/" + segTotal + L.t(" 段")));
                try {
                    SegResult sr = summarizeSegment(parts.get(j), j, parts.size());
                    if (sr.skipped) {
                        skipped.add(j);
                        skippedSegCount++;
                        r = skippedPlaceholder(j, parts.size());
                    } else {
                        r = sr.text;
                    }
                } catch (Exception e) {
                    if (!summaries.isEmpty()) {
                        cacheSegments(cacheKey, summaries);
                    }
                    String resume = summaries.isEmpty() ? ""
                            : L.t("。已完成 ") + summaries.size() + L.t(" 段并保留，网络恢复后再次点击开始可续跑");
                    throw new Exception(L.t("第 ") + (j + 1) + "/" + parts.size() + L.t(" 段失败：")
                            + e.getMessage() + resume, e);
                }
            }
            summaries.add(r);
            stage(L.t("分段总结"), j + 1, segTotal);
            setConvProgress(idx, dname + " · " + L.t("第 ") + (j + 1) + "/" + segTotal + L.t(" 段"),
                    ((j + 1) * 80) / Math.max(1, segTotal));
            partialSegments.put(cacheKey, new ArrayList<>(summaries));
            SegStore.put(this, cacheKey, summaries);
        }

        String base;
        if (!prefs.mergeResults) {
            base = joinSegments(summaries);
        } else {
            if (stopRequested) throw new StopRequested();
            runOnUiThread(() -> progressText.setText(
                    L.t("正在总结 (") + (idx + 1) + "/" + total + ") " + dname + L.t(" · 合并大总结")));
            stage(L.t("合并大总结"), 0, 1);
            setConvProgress(idx, dname + " · " + L.t("合并大总结"), 85);
            StringBuilder body = new StringBuilder();
            for (int j = 0; j < summaries.size(); j++) {
                // 跳过的段给模型看中性占位，避免「内容审核」字样把合并也带进拒答
                String seg = skipped.contains(j) ? L.t("（本段无可用内容）") : summaries.get(j);
                body.append("<summary index=\"").append(j + 1).append("\">\n")
                        .append(seg).append("\n</summary>\n");
            }
            String tags = Summarizer.mergeTags(prefs);
            if (!skipped.isEmpty()) {
                StringBuilder note = new StringBuilder("<skipped_segments>");
                for (int j : skipped) {
                    note.append("第 ").append(j + 1).append(" 段因内容审核被跳过；");
                }
                note.append("合并时不要为它补写内容，也不要因此缩短其它段。</skipped_segments>");
                tags = tags + "\n" + note;
            }
            try {
                String payload = Summarizer.taggedRequest(L.t("合并总结"), "merge", 0, 1,
                        Summarizer.detailChars(prefs, prefs.totalChars), "segment_summaries", body.toString(),
                        tags);
                if (!webCtx.isEmpty()) payload = webCtx + "\n\n" + payload;
                base = Summarizer.chat(prefs, payload, retryListener);
                if (Summarizer.looksRefused(base)) {
                    base = joinSegments(summaries);
                }
                stage(L.t("合并大总结"), 1, 1);
                setConvProgress(idx, dname + " · " + L.t("合并大总结"), 92);
            } catch (Exception e) {
                // 审核拦截不应把已经算好的各段一起丢掉：退回逐段拼接，照样能导出
                if (Summarizer.isModerationBlock(e)) {
                    base = joinSegments(summaries);
                    stage(L.t("合并大总结"), 1, 1);
                } else {
                    throw new Exception(L.t("合并大总结失败：") + e.getMessage()
                            + L.t("。各段已完成并保留，网络恢复后再次开始将直接重试合并。"), e);
                }
            }
        }
        dropSegments(cacheKey);
        if (!skipped.isEmpty()) {
            base = base.trim() + "\n\n---\n" + L.f(
                    "【跳过说明】第 %s 段被服务商内容审核拦截，未能总结；其余段落已完整保留。",
                    rangeText(skipped));
        }
        return appendExtras(c, base, idx, total);
    }

    /** 分段进度：内存 + 磁盘各存一份，App 被系统回收后还能接上。 */
    private void cacheSegments(String key, ArrayList<String> summaries) {
        if (summaries == null || summaries.isEmpty()) return;
        partialSegments.put(key, new ArrayList<>(summaries));
        runKeys.add(key);
        SegStore.put(this, key, summaries);
    }

    /** 只清本轮写过的进度，别的对话留在磁盘上的仍可续跑。 */
    private void clearRunProgress() {
        for (String k : runKeys) {
            partialSegments.remove(k);
            SegStore.remove(this, k);
        }
        runKeys.clear();
    }

    private void dropSegments(String key) {
        partialSegments.remove(key);
        SegStore.remove(this, key);
    }

    /** 逐段拼接：合并失败或用户关掉合并时使用。 */
    private String joinSegments(ArrayList<String> summaries) {
        StringBuilder joined = new StringBuilder();
        for (int j = 0; j < summaries.size(); j++) {
            joined.append(L.t("── 第 ")).append(j + 1).append("/").append(summaries.size())
                    .append(L.t(" 段 ──\n")).append(summaries.get(j)).append("\n\n");
        }
        return joined.toString().trim();
    }

    /** [1, 3] → "1、3"；连续区间折叠成 "1~3" 更省地方。 */
    private String rangeText(ArrayList<Integer> skipped) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < skipped.size()) {
            int start = skipped.get(i);
            int end = start;
            while (i + 1 < skipped.size() && skipped.get(i + 1) == end + 1) {
                end = skipped.get(++i);
            }
            if (sb.length() > 0) sb.append("、");
            sb.append(start + 1);
            if (end > start) sb.append("~").append(end + 1);
            i++;
        }
        return sb.toString();
    }

    /** 分段缓存键：设置或模型变化后不复用旧进度。 */
    private String summaryKey(ZipParser.Conv c) {
        return c.fileName + "|" + c.size + "|" + prefs.base.trim() + "|" + prefs.model.trim()
                + "|" + prefs.includeHistory + "|" + prefs.segmentEnabled + "|" + prefs.segments
                + "|" + prefs.perSegChars + "|" + prefs.mergeResults + "|" + prefs.totalChars
                + "|" + prefs.effectivePrompt().hashCode()
                + "|" + prefs.detailEnabled + "|" + (prefs.detailEnabled ? prefs.detail : -1)
                + "|" + prefs.contentLoose
                + "|" + prefs.coherence + "|" + prefs.styleMode
                + "|" + prefs.roleplay + "|" + prefs.summarizeThink;
    }

    /** 导出前统一收尾：先补附件清单，再补风格与迁移区块。 */
    private String appendExtras(ZipParser.Conv c, String base, int idx, int total) {
        return appendMigrationSections(c, appendAttachmentList(c, base), idx, total);
    }

    /**
     * 发给 AI 的文件清单。导出包里通常不含原文件，能还原的是「第几轮发了什么」，
     * 用来核对资料、找回文件名，也避免新对话里以为没发过附件。
     */
    private String appendAttachmentList(ZipParser.Conv c, String base) {
        if (!prefs.exportAttachments) return base;
        ArrayList<String> files;
        try {
            files = ZipParser.extractAttachments(c.text);
        } catch (Exception e) {
            return base;
        }
        if (files.isEmpty()) return base;
        StringBuilder sb = new StringBuilder(base == null ? "" : base.trim());
        sb.append("\n\n---\n").append(L.t("【发给 AI 的文件】")).append("\n")
                .append(L.f("这段对话里共找到 %d 个文件或图片，按发出的轮次排列；有文件本体的会一并导出到同一文件夹。",
                        files.size()))
                .append("\n");
        // 以前只列 60 条，超出的连名字都看不到；现在按解析上限全列出来
        int max = Math.min(files.size(), 300);
        for (int i = 0; i < max; i++) {
            sb.append("- ").append(files.get(i)).append("\n");
        }
        if (files.size() > max) {
            sb.append(L.f("（还有 %d 个未列出）", files.size() - max)).append("\n");
        }
        return sb.toString().trim();
    }

    /** 可选附加迁移信息；单项失败不影响已经完成的正文总结。 */
    private String appendMigrationSections(ZipParser.Conv c, String base, int idx, int total) {
        if (!prefs.extractStyle && !prefs.includeProfile) return base;
        StringBuilder out = new StringBuilder(base.trim());
        out.append("\n\n---\n【新对话迁移说明】\n")
                .append(L.t("以下附加区块来自原对话的最终生效分支，可作为新对话的背景与延续要求。"));

        if (prefs.extractStyle && !stopRequested) {
            final int mode = Math.max(0, Math.min(1, prefs.styleMode));
            final String stageName = mode == 0 ? L.t("提取近期状态") : L.t("提取说话风格");
            runOnUiThread(() -> progressText.setText(
                    L.t("正在总结 (") + (idx + 1) + "/" + total + ") " + displayTitle(c) + L.t(" · 提取 AI 说话风格")));
            stage(stageName, 0, 1);
            try {
                int sampleLen = mode == 0 ? 6000 : 16000;
                String sample = ZipParser.extractStyleSample(c.text, sampleLen);
                if (sample == null || sample.trim().isEmpty()) {
                    String full = ZipParser.extractDialogue(c.text, 2000000, false);
                    sample = full.length() > sampleLen ? full.substring(full.length() - sampleLen) : full;
                }
                String system = Summarizer.styleSystem(mode);
                String policy = mode == 0
                        ? "<source_policy>只看最终分支最末尾的 AI 回复，用于判断最近的语气与情绪；不得当作长期人设。</source_policy>"
                        : "<source_policy>综合最终分支的多个片段，只提炼反复出现的稳定特征，"
                        + "忽略一次性情绪波动与临时状态。</source_policy>";
                String payload = Summarizer.taggedRequest(
                        mode == 0 ? L.t("AI 近期状态提取") : L.t("AI 说话风格提取"),
                        "style", 0, 1, 1200, "final_branch_tail", sample, policy);
                String style = Summarizer.chatWithSystem(prefs, system, payload, retryListener);
                out.append("\n\n").append(style);
                stage(stageName, 1, 1);
            } catch (Exception e) {
                out.append("\n\n").append(Summarizer.styleTitle(mode))
                        .append("\n提取失败：").append(e.getMessage());
            }
        }

        if (prefs.includeProfile && !stopRequested) {
            try {
                String full = ZipParser.extractDialogue(c.text, 2000000, false);
                ArrayList<String> chunks = splitBySize(full, 24000);
                ArrayList<String> infos = new ArrayList<>();
                String system = "你是对话背景信息提取助手。只提取对话中明确提到、对迁移到新对话有用的现实信息，"
                        + "包括用户个人信息、出生日期、设备与手机型号、偏好习惯、行程安排和计划。"
                        + "不得推测，不得把角色扮演或虚构剧情当成用户现实信息；AI 角色设定不要写作用户信息。"
                        + "用户明确陈述优先于 AI 的推算；不同片段冲突时分别标注来源或时间，不得强行统一。"
                        + "区分用户、AI 与第三方信息，保留必要时间和条件。输出【用户信息、偏好与计划】及分点；"
                        + "没有明确依据时写“未发现有明确依据的信息”。";
                for (int j = 0; j < chunks.size(); j++) {
                    final int part = j;
                    final int count = chunks.size();
                    runOnUiThread(() -> progressText.setText(
                            L.t("正在总结 (") + (idx + 1) + "/" + total + ") " + displayTitle(c)
                                    + L.t(" · 提取迁移信息 ") + (part + 1) + "/" + count));
                    stage(L.t("提取迁移信息"), part, count);
                    String payload = Summarizer.taggedRequest(L.t("迁移信息提取"), "profile", j, chunks.size(),
                            1200, "final_branch_dialogue", chunks.get(j),
                            "<source_policy>仅提取最终分支明确陈述的信息，不采用废弃版本，不做任何推断。</source_policy>");
                    infos.add(Summarizer.chatWithSystem(prefs, system, payload, retryListener));
                    stage(L.t("提取迁移信息"), part + 1, count);
                }
                String profile;
                if (infos.size() == 1) {
                    profile = infos.get(0);
                } else {
                    StringBuilder all = new StringBuilder();
                    for (int j = 0; j < infos.size(); j++) {
                        all.append("<information_part index=\"").append(j + 1).append("\">\n")
                                .append(infos.get(j)).append("\n</information_part>\n");
                    }
                    runOnUiThread(() -> progressText.setText(
                            L.t("正在总结 (") + (idx + 1) + "/" + total + ") " + displayTitle(c) + L.t(" · 合并迁移信息")));
                    stage(L.t("合并迁移信息"), 0, 1);
                    String payload = Summarizer.taggedRequest(L.t("迁移信息合并"), "profile_merge", 0, 1,
                            Math.min(4000, prefs.totalChars), "information_parts", all.toString(),
                            "<source_policy>去重并解决重复表述；不得新增、推测或把虚构内容改成现实事实。"
                                    + "用户明确陈述优先于 AI 推算；冲突信息标注时间和来源，不得强行统一。</source_policy>");
                    profile = Summarizer.chatWithSystem(prefs, system, payload, retryListener);
                    stage(L.t("合并迁移信息"), 1, 1);
                }
                out.append("\n\n").append(profile);
            } catch (Exception e) {
                out.append("\n\n【用户信息、偏好与计划】\n提取失败：").append(e.getMessage());
            }
        }
        return out.toString();
    }

    private static ArrayList<String> splitBySize(String text, int maxChars) {
        if (text == null || text.isEmpty()) {
            ArrayList<String> empty = new ArrayList<>();
            empty.add("");
            return empty;
        }
        int count = Math.max(1, (int) Math.ceil(text.length() / (double) maxChars));
        return splitText(text, count);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    /** 把文本大致均分成 n 段，优先在换行处断开。 */
    private static ArrayList<String> splitText(String s, int n) {
        ArrayList<String> out = new ArrayList<>();
        int len = s.length();
        if (n <= 1 || len == 0) {
            out.add(s);
            return out;
        }
        int chunk = (int) Math.ceil(len / (double) n);
        int start = 0;
        while (start < len) {
            int end = Math.min(len, start + chunk);
            if (end < len) {
                int nl = s.lastIndexOf('\n', end);
                if (nl > start + chunk / 2) end = nl + 1;
            }
            out.add(s.substring(start, end));
            start = end;
        }
        return out;
    }

    // ---------------- 列表 Adapter ----------------

    private class ConvAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return convs.size();
        }

        @Override
        public Object getItem(int position) {
            return convs.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            final ZipParser.Conv conv = convs.get(position);

            LinearLayout wrap = new LinearLayout(MainActivity.this);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setPadding(0, 0, 0, Ui.dp(MainActivity.this, 8));

            LinearLayout row = Ui.row(MainActivity.this);
            row.setPadding(Ui.dp(MainActivity.this, 16), Ui.dp(MainActivity.this, 14),
                    Ui.dp(MainActivity.this, 14), Ui.dp(MainActivity.this, 14));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(conv.selected
                    ? Theme.blend(p.primary, p.digitBg, p.night ? 0.70f : 0.82f)
                    : p.digitBg);
            bg.setCornerRadius(Ui.dp(MainActivity.this, 20));
            bg.setStroke(Math.max(1, Ui.dp(MainActivity.this, 1)),
                    conv.selected ? Theme.withAlpha(p.primary, 0xB0) : p.outline);
            row.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(p.ripple), bg, null));

            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView title = Ui.text(MainActivity.this, displayTitle(conv), 15, p.textPrimary);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(title);
            TextView sub = Ui.text(MainActivity.this,
                    conv.fileName + " · " + ZipParser.fmtSize(conv.size), 12, p.textSecondary);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            sub.setPadding(0, Ui.dp(MainActivity.this, 5), 0, 0);
            col.addView(sub);
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

            final CheckDot dot = new CheckDot(MainActivity.this);
            dot.setColors(p.primary, Theme.blend(p.textSecondary, p.digitBg, 0.30f), p.onPrimary);
            dot.setChecked(conv.selected, false);
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(
                    Ui.dp(MainActivity.this, 26), Ui.dp(MainActivity.this, 26));
            dotLp.leftMargin = Ui.dp(MainActivity.this, 10);
            row.addView(dot, dotLp);

            wrap.addView(row);
            row.setOnClickListener(v -> {
                conv.selected = !conv.selected;
                dot.setChecked(conv.selected, true);
                // 选中态的底色要跟着变，直接重绘这一行
                GradientDrawable nbg = new GradientDrawable();
                nbg.setColor(conv.selected
                        ? Theme.blend(p.primary, p.digitBg, p.night ? 0.70f : 0.82f)
                        : p.digitBg);
                nbg.setCornerRadius(Ui.dp(MainActivity.this, 20));
                nbg.setStroke(Math.max(1, Ui.dp(MainActivity.this, 1)),
                        conv.selected ? Theme.withAlpha(p.primary, 0xB0) : p.outline);
                row.setBackground(new RippleDrawable(
                        ColorStateList.valueOf(p.ripple), nbg, null));
            });
            row.setOnLongClickListener(v -> {
                renameConv(conv);
                return true;
            });
            return wrap;
        }
    }
}
