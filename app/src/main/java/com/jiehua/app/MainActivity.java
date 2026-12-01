package com.jiehua.app;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;

/**
 * 主界面：上传 zip →（可选 AI 分析结构）→ 勾选对话 → 分段/合并总结 → 按对话批量导出 TXT。
 * 整页只有一个 ListView 滚动容器。
 */
public class MainActivity extends Activity {

    private static class Result {
        String title, text;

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
    private volatile boolean summaryRunning;
    private volatile boolean stopRequested;
    private BaseAdapter adapter;
    private TextView uploadInfo, progressText, emptyHint, setupBanner, stageText;
    private ProgressBar bar, stageBar;
    private EditText fileName;
    private Button startBtn, aiBtn, stopBtn;
    private LinearLayout convProgBox;
    private LinearLayout exportCard;
    private final ArrayList<TextView> convLabels = new ArrayList<>();
    private final ArrayList<ProgressBar> convBars = new ArrayList<>();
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
        root.setBackgroundColor(p.wallpaper == 0 ? p.bg : 0x00000000);
        root.setPadding(pad, pad, pad, pad);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(pad, pad + insets.getSystemWindowInsetTop(),
                    pad, pad + insets.getSystemWindowInsetBottom());
            return insets;
        });

        LinearLayout header = Ui.row(this);
        TextView title = Ui.text(this, L.t("对话总结"), 26, p.textPrimary);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView settings = Ui.text(this, L.t("高级设置"), 15, p.primary);
        settings.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), 0, Ui.dp(this, 8));
        settings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        header.addView(settings);
        root.addView(header);

        // 未配置 API 时的提示条：点一下回到设置向导
        setupBanner = Ui.text(this, L.t("还没有配置 API Key，点这里完成设置 →"), 13, p.primary);
        setupBanner.setGravity(Gravity.CENTER);
        setupBanner.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        GradientDrawable bannerBg = new GradientDrawable();
        bannerBg.setColor(Theme.withAlpha(p.primary, 0x1C));
        bannerBg.setCornerRadius(Ui.dp(this, 14));
        setupBanner.setBackground(bannerBg);
        setupBanner.setOnClickListener(v ->
                startActivity(new Intent(this, SetupWizardActivity.class)));
        root.addView(setupBanner, Ui.margins(0, Ui.dp(this, 14), 0, 0));
        setupBanner.setVisibility(prefs.key.trim().isEmpty() ? View.VISIBLE : View.GONE);

        ListView listView = new ListView(this);
        listView.setDividerHeight(0);
        listView.setBackgroundColor(0x00000000);
        listView.setClipToPadding(false);

        // ---------- header：上传卡片 + AI 分析 + 列表标题 ----------
        LinearLayout headerView = new LinearLayout(this);
        headerView.setOrientation(LinearLayout.VERTICAL);

        LinearLayout uploadCard = Ui.card(this, p.digitBg);
        uploadCard.setGravity(Gravity.CENTER_HORIZONTAL);
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        uploadCard.setForeground(getDrawable(tv.resourceId));
        uploadCard.setOnClickListener(v -> selectZip());
        TextView upTitle = Ui.title(this, L.t("上传对话文件"), p.textPrimary);
        upTitle.setTextSize(20);
        upTitle.setGravity(Gravity.CENTER);
        uploadCard.addView(upTitle);
        TextView upSub = Ui.text(this,
                L.t("支持 zip / txt / json，点击选择文件"), 13, p.textSecondary);
        upSub.setGravity(Gravity.CENTER);
        upSub.setPadding(0, Ui.dp(this, 6), 0, 0);
        uploadCard.addView(upSub);
        uploadInfo = Ui.text(this, L.t("尚未选择文件"), 12, p.primary);
        uploadInfo.setGravity(Gravity.CENTER);
        uploadInfo.setPadding(0, Ui.dp(this, 10), 0, 0);
        uploadCard.addView(uploadInfo);
        headerView.addView(uploadCard, Ui.margins(0, Ui.dp(this, 16), 0, 0));

        aiBtn = Ui.button(this, L.t("AI 分析文件结构（提高读取准确度）"), p.opBg, p.opText, p.ripple);
        aiBtn.setTextSize(14);
        aiBtn.setOnClickListener(v -> aiAnalyze());
        LinearLayout.LayoutParams aiLp = Ui.margins(0, Ui.dp(this, 12), 0, 0);
        aiLp.height = Ui.dp(this, 46);
        headerView.addView(aiBtn, aiLp);

        LinearLayout listHeader = Ui.row(this);
        listHeader.setPadding(Ui.dp(this, 4), Ui.dp(this, 24), Ui.dp(this, 4), Ui.dp(this, 4));
        listHeader.addView(Ui.title(this, L.t("文件解析结果 · 选择要总结的对话"), p.textPrimary),
                new LinearLayout.LayoutParams(0, -2, 1f));
        TextView selectAll = Ui.text(this, L.t("全选 / 全不选"), 13, p.primary);
        selectAll.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), 0, Ui.dp(this, 4));
        selectAll.setOnClickListener(v -> toggleAll());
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

        startBtn = Ui.button(this, L.t("点击开始总结对话"), p.primary, p.onPrimary, p.ripple);
        startBtn.setOnClickListener(v -> startSummary());
        LinearLayout.LayoutParams startLp = Ui.margins(0, Ui.dp(this, 16), 0, 0);
        startLp.height = Ui.dp(this, 56);
        footerView.addView(startBtn, startLp);

        // 停止按钮：与开始按钮占同一位置，只在总结进行时显示
        stopBtn = Ui.button(this, L.t("停止总结"), p.opBg, 0xFFE5484D, p.ripple);
        stopBtn.setOnClickListener(v -> requestStop());
        stopBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams stopLp = Ui.margins(0, Ui.dp(this, 16), 0, 0);
        stopLp.height = Ui.dp(this, 56);
        footerView.addView(stopBtn, stopLp);

        // 总进度：所有已勾选对话的完成比例
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setVisibility(View.GONE);
        footerView.addView(bar, Ui.margins(0, Ui.dp(this, 12), 0, 0));

        // 阶段：文字在前（写明这一步在干什么 + xx/xx），条形在后
        stageText = Ui.text(this, "", 12, p.primary);
        stageText.setVisibility(View.GONE);
        footerView.addView(stageText, Ui.margins(0, Ui.dp(this, 10), 0, 0));
        stageBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        stageBar.setVisibility(View.GONE);
        footerView.addView(stageBar, Ui.margins(0, Ui.dp(this, 6), 0, 0));

        // 每个对话一行：文件名 + 当前动作 + 自己的进度条
        convProgBox = new LinearLayout(this);
        convProgBox.setOrientation(LinearLayout.VERTICAL);
        convProgBox.setVisibility(View.GONE);
        footerView.addView(convProgBox, Ui.margins(0, Ui.dp(this, 12), 0, 0));

        progressText = Ui.text(this, "", 12, p.textSecondary);
        progressText.setVisibility(View.GONE);
        footerView.addView(progressText, Ui.margins(0, Ui.dp(this, 8), 0, 0));

        exportCard = Ui.card(this, p.digitBg);
        exportCard.setVisibility(View.GONE); // 没总结完就没东西可导，先不占位
        exportCard.addView(Ui.title(this, L.t("导出总结对话 TXT（一个对话一个文件）"), p.textPrimary));
        LinearLayout exportRow = Ui.row(this);
        exportRow.setPadding(0, Ui.dp(this, 14), 0, 0);
        fileName = Ui.input(this, L.t("文件名前缀（留空则直接用对话名）"), p.bg, p.textPrimary, p.textSecondary);
        exportRow.addView(fileName, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView ext = Ui.text(this, ".txt", 15, p.textSecondary);
        ext.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        exportRow.addView(ext);
        Button saveBtn = Ui.button(this, L.t("保存到"), p.opBg, p.opText, p.ripple);
        saveBtn.setOnClickListener(v -> exportTxt());
        exportRow.addView(saveBtn, new LinearLayout.LayoutParams(-2, Ui.dp(this, 48)));
        exportCard.addView(exportRow);
        footerView.addView(exportCard, Ui.margins(0, Ui.dp(this, 16), 0, Ui.dp(this, 8)));

        listView.addFooterView(footerView, null, false);

        adapter = new ConvAdapter();
        listView.setAdapter(adapter);
        root.addView(listView, new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(Ui.withWallpaper(this, Ui.shell(this, root, p.bg, prefs.wallpaper != 0),
                Theme.wallpaperDrawable(this, prefs), p.bg, p.night));

        if (!prefs.wizardDone) {
            startActivity(new Intent(this, SetupWizardActivity.class));
        }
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
            new Thread(() -> {
                try {
                    boolean archive = fileNameShown.toLowerCase().endsWith(".zip");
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
        new Thread(() -> {
            int ok = 0;
            try {
                Uri parent = DocumentsContract.buildDocumentUriUsingTree(treeUri,
                        DocumentsContract.getTreeDocumentId(treeUri));
                String prefix = fileName.getText().toString().trim();
                for (Result r : results) {
                    // 一个对话一个文件，文件名直接用这个对话的名字（可在列表里长按改）
                    String base = r.title == null || r.title.trim().isEmpty()
                            ? L.t("对话总结") : r.title.trim();
                    String name = prefix.isEmpty() ? base : prefix + " - " + base;
                    name = sanitize(name) + ".txt";
                    Uri doc = DocumentsContract.createDocument(getContentResolver(), parent, "text/plain", name);
                    if (doc == null) continue;
                    OutputStream os = getContentResolver().openOutputStream(doc);
                    if (os != null) {
                        os.write(r.text.getBytes("UTF-8"));
                        os.close();
                        ok++;
                    }
                }
            } catch (Exception e) {
                runOnUiThread(() -> toast(L.t("导出出错：") + e.getMessage()));
            }
            final int done = ok;
            runOnUiThread(() -> toast(L.t("已导出 ") + done + L.t(" 个 TXT 文件")));
        }).start();
    }

    private static String sanitize(String s) {
        String t = s.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (t.length() > 60) t = t.substring(0, 60);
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
                    results.add(new Result(dname, out));
                    runOnUiThread(() -> setConvProgressNow(idx, dname + L.t(" · 已完成"), 100));
                } catch (StopRequested e) {
                    stopped = true;
                    runOnUiThread(() -> setConvProgressNow(idx, dname + L.t(" · 已停止"), 0));
                    break;
                } catch (Exception e) {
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
        summaryRunning = false;
        stopRequested = false;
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

        if (stopped) {
            progressText.setText(L.t("已停止 · 完成 ") + okCount + L.t(" 个，已完成的分段会保留，再点开始可继续")
                    + extra);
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

    /** 用户点了停止：只标记，当前这一段请求会先跑完。 */
    private void requestStop() {
        if (!summaryRunning) return;
        stopRequested = true;
        stopBtn.setEnabled(false);
        stopBtn.setText(L.t("正在停止…"));
        progressText.setText(L.t("正在停止：当前这段请求跑完后就会停下，已完成的段落会保留"));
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

            ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            pb.setMax(100);
            pb.setProgress(0);
            row.addView(pb, Ui.margins(0, Ui.dp(this, 4), 0, 0));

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
        convBars.get(i).setProgress(Math.max(0, Math.min(100, pct)));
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

    private String summarizeOne(ZipParser.Conv c, int idx, int total) throws Exception {
        final String dname = displayTitle(c);
        // 分段策略：超过 1MB 强制分段（默认 5 段）；没超过就一次读完，不再硬切
        boolean big = c.size > 1024 * 1024;
        int n = (big && prefs.segmentEnabled) ? Math.max(2, Math.min(50, prefs.segments)) : 1;

        String dialogue = ZipParser.extractDialogue(c.text, big ? 2000000 : 400000,
                prefs.includeHistory);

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
            String base = Summarizer.chat(prefs, payload, retryListener);
            stage(L.t("总结"), 1, 1);
            setConvProgress(idx, dname + " · " + L.t("单段总结"), 90);
            return appendMigrationSections(c, base, idx, total);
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
                    String payload = Summarizer.taggedRequest(L.t("对话总结"), "segment", j, parts.size(),
                            Summarizer.detailChars(prefs, prefs.perSegChars), "dialogue", parts.get(j),
                            Summarizer.summaryTags(prefs, false));
                    r = Summarizer.chat(prefs, payload, retryListener);
                } catch (Exception e) {
                    if (!summaries.isEmpty()) {
                        partialSegments.put(cacheKey, new ArrayList<>(summaries));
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
        }

        String base;
        if (!prefs.mergeResults) {
            StringBuilder joined = new StringBuilder();
            for (int j = 0; j < summaries.size(); j++) {
                joined.append(L.t("── 第 ")).append(j + 1).append("/").append(summaries.size())
                        .append(L.t(" 段 ──\n")).append(summaries.get(j)).append("\n\n");
            }
            base = joined.toString().trim();
        } else {
            if (stopRequested) throw new StopRequested();
            runOnUiThread(() -> progressText.setText(
                    L.t("正在总结 (") + (idx + 1) + "/" + total + ") " + dname + L.t(" · 合并大总结")));
            stage(L.t("合并大总结"), 0, 1);
            setConvProgress(idx, dname + " · " + L.t("合并大总结"), 85);
            StringBuilder body = new StringBuilder();
            for (int j = 0; j < summaries.size(); j++) {
                body.append("<summary index=\"").append(j + 1).append("\">\n")
                        .append(summaries.get(j)).append("\n</summary>\n");
            }
            try {
                String payload = Summarizer.taggedRequest(L.t("合并总结"), "merge", 0, 1,
                        Summarizer.detailChars(prefs, prefs.totalChars), "segment_summaries", body.toString(),
                        Summarizer.mergeTags(prefs));
                if (!webCtx.isEmpty()) payload = webCtx + "\n\n" + payload;
                base = Summarizer.chat(prefs, payload, retryListener);
                stage(L.t("合并大总结"), 1, 1);
                setConvProgress(idx, dname + " · " + L.t("合并大总结"), 92);
            } catch (Exception e) {
                throw new Exception(L.t("合并大总结失败：") + e.getMessage()
                        + L.t("。各段已完成并保留，网络恢复后再次开始将直接重试合并。"), e);
            }
        }
        partialSegments.remove(cacheKey);
        return appendMigrationSections(c, base, idx, total);
    }

    /** 分段缓存键：设置或模型变化后不复用旧进度。 */
    private String summaryKey(ZipParser.Conv c) {
        return c.fileName + "|" + c.size + "|" + prefs.base.trim() + "|" + prefs.model.trim()
                + "|" + prefs.includeHistory + "|" + prefs.segmentEnabled + "|" + prefs.segments
                + "|" + prefs.perSegChars + "|" + prefs.mergeResults + "|" + prefs.totalChars
                + "|" + prefs.effectivePrompt().hashCode()
                + "|" + prefs.detailEnabled + "|" + (prefs.detailEnabled ? prefs.detail : -1)
                + "|" + prefs.contentLoose
                + "|" + prefs.coherence + "|" + prefs.styleMode;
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
            LinearLayout row = Ui.row(MainActivity.this);
            row.setPadding(Ui.dp(MainActivity.this, 4), Ui.dp(MainActivity.this, 12),
                    Ui.dp(MainActivity.this, 4), Ui.dp(MainActivity.this, 12));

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
            sub.setPadding(0, Ui.dp(MainActivity.this, 4), 0, 0);
            col.addView(sub);
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

            final CheckBox cb = new CheckBox(MainActivity.this);
            cb.setChecked(conv.selected);
            cb.setClickable(false);
            cb.setFocusable(false);
            row.addView(cb);
            row.setOnClickListener(v -> {
                conv.selected = !conv.selected;
                cb.setChecked(conv.selected);
            });
            row.setOnLongClickListener(v -> {
                renameConv(conv);
                return true;
            });
            return row;
        }
    }
}
