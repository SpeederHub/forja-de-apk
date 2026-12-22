package br.com.forjaapk;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebViewClient;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import br.com.forjaapk.core.ApkGenerator;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Forja de APK: gera APKs Android instaláveis a partir de HTML, ZIP, pasta,
 * arquivos, código editado no aparelho, modelos ou URL — tudo offline,
 * assinando com a chave guardada no próprio celular.
 */
public class MainActivity extends Activity {

    private static final int REQ_ZIP = 101;
    private static final int REQ_HTML = 102;
    private static final int REQ_FOLDER = 103;
    private static final int REQ_ICON = 104;
    private static final int REQ_SAVE = 105;
    private static final int REQ_SPLASH_IMAGE = 106;
    private static final int REQ_EXPORT_KEY = 107;
    private static final int REQ_IMPORT_KEY = 108;
    private static final int REQ_EXPORT_CERT = 109;
    private static final int REQ_EXPORT_GRADLE = 110;

    private Store store;
    private String screen = "home";
    private Project current;
    private int wizardStep = 1;
    private boolean generating;
    private File lastGenerated;
    private File pendingSave;
    private final List<String> buildLog = new ArrayList<>();

    // campos do passo atual do assistente
    private EditText nameInput, packageInput, versionNameInput, versionCodeInput, authorInput;
    private EditText urlInput, splashTextInput;
    private EditText themeColorInput, statusColorInput, navColorInput, backgroundColorInput;
    private EditText darkBgColorInput, menuItemsInput, adTextInput, adUrlInput;
    private EditText purchaseLabelInput, purchaseUrlInput, reminderTimeInput;
    private EditText reminderTitleInput, reminderBodyInput, userAgentInput;
    private EditText customCssInput, customJsInput, blockedDomainsInput;
    private byte[] pendingExportBytes;
    private String pendingImportPassword;
    private boolean updatingPackage;

    // editor de código
    private EditText codeEditor;
    private WebView editorPreview;
    private final List<String> undoStack = new ArrayList<>();
    private final List<String> redoStack = new ArrayList<>();
    private boolean suppressUndo;
    private long lastUndoPush;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new Store(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Color.WHITE);
        if (Build.VERSION.SDK_INT >= 23) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        showHome();
    }

    // ---------- estrutura da tela ----------

    private void setScreen(String name, View content, boolean bottomNav) {
        screen = name;
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);
        root.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        if (bottomNav) root.addView(bottomNav());
        setContentView(root);
    }

    private ScrollView scrollPage(LinearLayout page) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        page.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 28));
        scroll.addView(page);
        return scroll;
    }

    private LinearLayout bottomNav() {
        LinearLayout nav = Ui.row(this);
        nav.setBackgroundColor(Color.WHITE);
        nav.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 10));
        nav.setElevation(Ui.dp(this, 6));
        String[][] items = {
                {"home", "🏠", "Início"},
                {"projects", "📱", "Meus apps"},
                {"templates", "🧩", "Modelos"},
                {"settings", "⚙️", "Ajustes"},
        };
        for (String[] item : items) {
            LinearLayout cell = Ui.column(this);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 2));
            boolean selected = screen.equals(item[0]);
            if (selected) cell.setBackground(Ui.rounded(Ui.CHIP_BG, 14, this));
            TextView icon = Ui.text(this, item[1], 20, Ui.INK, false);
            icon.setGravity(Gravity.CENTER);
            TextView label = Ui.text(this, item[2], 12,
                    selected ? Ui.PRIMARY_DARK : Ui.MUTED, selected);
            label.setGravity(Gravity.CENTER);
            cell.addView(icon);
            cell.addView(label);
            cell.setOnClickListener(v -> {
                switch (item[0]) {
                    case "projects": showProjects(); break;
                    case "templates": showTemplates(); break;
                    case "settings": showSettings(); break;
                    default: showHome();
                }
            });
            nav.addView(cell, Ui.weight(1));
        }
        return nav;
    }

    private LinearLayout pageHeader(String title, String subtitle) {
        LinearLayout header = Ui.column(this);
        header.addView(Ui.text(this, title, 28, Ui.INK, true));
        if (subtitle != null) {
            TextView sub = Ui.text(this, subtitle, 15, Ui.MUTED, false);
            header.addView(sub, Ui.withTop(sub, this, 4));
        }
        return header;
    }

    // ---------- início ----------

    private void showHome() {
        current = null;
        LinearLayout page = Ui.column(this);
        page.addView(pageHeader("Forja de APK", "HTML vira app Android, direto no seu celular."));

        LinearLayout hero = Ui.column(this);
        hero.setBackground(Ui.heroGradient(this));
        hero.setPadding(Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20));
        hero.addView(Ui.text(this, "Crie apps Android de verdade\ncom HTML, CSS e JS", 23, Color.WHITE, true));
        TextView heroSub = Ui.text(this,
                "Sem PC, sem marca d'água. APK assinado, pronto para instalar ou compartilhar.",
                15, 0xE6FFFFFF, false);
        hero.addView(heroSub, Ui.withTop(heroSub, this, 8));
        LinearLayout heroButtons = Ui.row(this);
        Button quick = Ui.button(this, "⚡ Build rápido", Color.WHITE, Ui.PRIMARY_DARK);
        quick.setOnClickListener(v -> startSource(Project.SOURCE_CODE, true));
        Button models = Ui.button(this, "Modelos", 0x33FFFFFF, Color.WHITE);
        models.setOnClickListener(v -> showTemplates());
        heroButtons.addView(quick, Ui.weight(1));
        LinearLayout.LayoutParams modelsParams = Ui.weight(1);
        modelsParams.leftMargin = Ui.dp(this, 10);
        heroButtons.addView(models, modelsParams);
        hero.addView(heroButtons, Ui.withTop(heroButtons, this, 16));
        page.addView(hero, Ui.withTop(hero, this, 18));

        TextView section = Ui.text(this, "Criar um app a partir de", 18, Ui.INK, true);
        page.addView(section, Ui.withTop(section, this, 22));

        String[][] sources = {
                {Project.SOURCE_URL, "🌐", "URL do site"},
                {Project.SOURCE_ZIP, "📦", "Arquivo ZIP"},
                {Project.SOURCE_HTML, "📄", "Arquivos HTML"},
                {Project.SOURCE_FOLDER, "📁", "Pasta"},
                {Project.SOURCE_CODE, "</>", "Código HTML"},
                {Project.SOURCE_TEMPLATE, "🧩", "Modelos"},
        };
        for (int rowIndex = 0; rowIndex < 2; rowIndex++) {
            LinearLayout row = Ui.row(this);
            for (int col = 0; col < 3; col++) {
                String[] source = sources[rowIndex * 3 + col];
                LinearLayout card = Ui.column(this);
                card.setGravity(Gravity.CENTER);
                card.setBackground(Ui.roundedStroke(Ui.CARD, Ui.LINE, 18, this));
                card.setPadding(Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 14));
                TextView icon = Ui.text(this, source[1], 26, Ui.PRIMARY, true);
                icon.setGravity(Gravity.CENTER);
                TextView label = Ui.text(this, source[2], 13, Ui.INK, true);
                label.setGravity(Gravity.CENTER);
                card.addView(icon);
                card.addView(label, Ui.withTop(label, this, 8));
                card.setOnClickListener(v -> {
                    if (Project.SOURCE_TEMPLATE.equals(source[0])) showTemplates();
                    else startSource(source[0], false);
                });
                LinearLayout.LayoutParams params = Ui.weight(1);
                if (col > 0) params.leftMargin = Ui.dp(this, 10);
                row.addView(card, params);
            }
            page.addView(row, Ui.withTop(row, this, 10));
        }

        if (!store.projects.isEmpty()) {
            TextView recent = Ui.text(this, "Apps recentes", 18, Ui.INK, true);
            page.addView(recent, Ui.withTop(recent, this, 24));
            int shown = 0;
            for (Project project : store.projects) {
                if (shown++ >= 3) break;
                page.addView(projectCard(project), Ui.withTop(page, this, 10));
            }
        }

        LinearLayout tip = Ui.column(this);
        tip.setBackground(Ui.rounded(0xFFFFF3D6, 18, this));
        tip.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        tip.addView(Ui.text(this, "💡 Dica da forja", 15, 0xFF8A5A00, true));
        TextView tipText = Ui.text(this,
                "Um ZIP com index.html na raiz vira APK em segundos. O app gerado pesa só "
                        + "uns 20 KB além do seu conteúdo, funciona offline e salva dados "
                        + "com localStorage, igual a um site.",
                14, 0xFF6B4E00, false);
        tip.addView(tipText, Ui.withTop(tipText, this, 6));
        page.addView(tip, Ui.withTop(tip, this, 22));

        setScreen("home", scrollPage(page), true);
    }

    private LinearLayout projectCard(Project project) {
        LinearLayout card = Ui.card(this);
        LinearLayout row = Ui.row(this);
        ImageView icon = new ImageView(this);
        icon.setImageBitmap(IconMaker.make(project, store.iconImageFile(project), Ui.dp(this, 56)));
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)));
        LinearLayout texts = Ui.column(this);
        texts.addView(Ui.text(this, project.name, 17, Ui.INK, true));
        texts.addView(Ui.text(this, project.packageName + " • v" + project.versionName,
                13, Ui.MUTED, false));
        String status = project.lastBuiltAt > 0
                ? "APK gerado " + new SimpleDateFormat("dd/MM HH:mm", Locale.US)
                        .format(new Date(project.lastBuiltAt))
                : "Ainda sem APK gerado";
        texts.addView(Ui.text(this, status, 13,
                project.lastBuiltAt > 0 ? Ui.SUCCESS : Ui.MUTED, false));
        LinearLayout.LayoutParams textsParams = Ui.weight(1);
        textsParams.leftMargin = Ui.dp(this, 12);
        row.addView(texts, textsParams);
        card.addView(row);
        LinearLayout actions = Ui.row(this);
        Button edit = Ui.secondaryButton(this, "Editar");
        edit.setOnClickListener(v -> openProject(project, 1));
        Button build = Ui.primaryButton(this, "⚡ Gerar APK");
        build.setOnClickListener(v -> openProject(project, 13));
        actions.addView(edit, Ui.weight(1));
        LinearLayout.LayoutParams buildParams = Ui.weight(1);
        buildParams.leftMargin = Ui.dp(this, 10);
        actions.addView(build, buildParams);
        card.addView(actions, Ui.withTop(actions, this, 12));
        card.setOnClickListener(v -> openProject(project, 1));
        return card;
    }

    private void showProjects() {
        LinearLayout page = Ui.column(this);
        page.addView(pageHeader("Meus apps",
                store.projects.size() + " projeto(s) nesta forja"));
        if (store.projects.isEmpty()) {
            LinearLayout empty = Ui.card(this);
            empty.setGravity(Gravity.CENTER);
            empty.addView(Ui.text(this, "🔨", 40, Ui.INK, false));
            TextView text = Ui.text(this,
                    "Nenhum app ainda.\nCrie o primeiro a partir de um ZIP, código ou modelo.",
                    15, Ui.MUTED, false);
            text.setGravity(Gravity.CENTER);
            empty.addView(text, Ui.withTop(text, this, 10));
            Button create = Ui.primaryButton(this, "Criar meu primeiro app");
            create.setOnClickListener(v -> showHome());
            empty.addView(create, Ui.withTop(create, this, 16));
            page.addView(empty, Ui.withTop(empty, this, 20));
        } else {
            for (Project project : store.projects) {
                LinearLayout card = projectCard(project);
                Button delete = Ui.ghostButton(this, "Excluir projeto");
                delete.setTextColor(Ui.ERROR);
                delete.setOnClickListener(v -> confirmDelete(project));
                card.addView(delete, Ui.withTop(delete, this, 4));
                page.addView(card, Ui.withTop(card, this, 12));
            }
        }
        setScreen("projects", scrollPage(page), true);
    }

    private void confirmDelete(Project project) {
        new AlertDialog.Builder(this)
                .setTitle("Excluir \"" + project.name + "\"?")
                .setMessage("O projeto e o conteúdo importado serão apagados da Forja. "
                        + "APKs já instalados no aparelho não são afetados.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Excluir", (dialog, which) -> {
                    store.delete(project);
                    toast("Projeto excluído");
                    showProjects();
                })
                .show();
    }

    private void showTemplates() {
        LinearLayout page = Ui.column(this);
        page.addView(pageHeader("Modelos",
                "Um toque e o modelo vira um projeto seu, editável."));
        for (Templates.Template template : Templates.all()) {
            LinearLayout card = Ui.card(this);
            LinearLayout row = Ui.row(this);
            TextView badge = Ui.text(this, template.emoji, 26, Ui.INK, false);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(Ui.rounded(Ui.parseColor(template.color, Ui.PRIMARY), 16, this));
            row.addView(badge, new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)));
            LinearLayout texts = Ui.column(this);
            texts.addView(Ui.text(this, template.name, 17, Ui.INK, true));
            texts.addView(Ui.text(this, template.description, 14, Ui.MUTED, false));
            LinearLayout.LayoutParams textsParams = Ui.weight(1);
            textsParams.leftMargin = Ui.dp(this, 12);
            row.addView(texts, textsParams);
            TextView arrow = Ui.text(this, "›", 28, Ui.MUTED, false);
            row.addView(arrow);
            card.addView(row);
            card.setOnClickListener(v -> createFromTemplate(template));
            page.addView(card, Ui.withTop(card, this, 12));
        }
        setScreen("templates", scrollPage(page), true);
    }

    private void createFromTemplate(Templates.Template template) {
        Project project = store.create(Project.SOURCE_TEMPLATE);
        project.name = template.name;
        project.packageName = Project.packageFor(template.name);
        project.iconColor = template.color;
        project.splashColor = template.color;
        project.sourceLabel = template.name;
        try {
            Store.writeText(new File(store.wwwDir(project), "index.html"), template.html);
        } catch (Exception e) {
            toast("Não consegui criar o modelo: " + e.getMessage());
        }
        store.save();
        openProject(project, 1);
    }

    private void showSettings() {
        LinearLayout page = Ui.column(this);
        page.addView(pageHeader("Ajustes", "Chave de assinatura e armazenamento."));

        LinearLayout keyCard = Ui.card(this);
        keyCard.addView(Ui.text(this, "🔑 Chave de assinatura", 17, Ui.INK, true));
        String fingerprint = KeyManager.fingerprint(this, KeyManager.MODE_EXPORTABLE);
        TextView keyText = Ui.text(this,
                "Chave exportável (recomendada) — SHA-256:\n" + fingerprint
                        + (KeyManager.deviceKeyExists()
                                ? "\n\nChave deste aparelho (v1) também existe: "
                                        + KeyManager.fingerprint(this, KeyManager.MODE_DEVICE)
                                : ""),
                13, Ui.MUTED, false);
        keyText.setTypeface(Typeface.MONOSPACE);
        keyCard.addView(keyText, Ui.withTop(keyText, this, 8));
        TextView warning = Ui.text(this,
                "Apps gerados com a mesma chave instalam por cima da versão anterior. "
                        + "Salve um backup da chave exportável (.p12 com senha) na etapa 12 "
                        + "de qualquer projeto: com ele, você continua atualizando seus "
                        + "apps mesmo trocando de celular.",
                14, Ui.INK, false);
        keyCard.addView(warning, Ui.withTop(warning, this, 10));
        page.addView(keyCard, Ui.withTop(keyCard, this, 18));

        LinearLayout storageCard = Ui.card(this);
        storageCard.addView(Ui.text(this, "🗄️ Armazenamento", 17, Ui.INK, true));
        long projectsSize = Store.dirSize(new File(getFilesDir(), "projects"));
        long outputSize = Store.dirSize(store.outputDir());
        TextView storageText = Ui.text(this,
                "Projetos: " + store.projects.size() + " (" + Store.formatSize(projectsSize) + ")\n"
                        + "APKs gerados guardados: " + Store.formatSize(outputSize),
                14, Ui.MUTED, false);
        storageCard.addView(storageText, Ui.withTop(storageText, this, 8));
        Button clearOutput = Ui.secondaryButton(this, "Limpar APKs gerados guardados");
        clearOutput.setOnClickListener(v -> {
            File[] files = store.outputDir().listFiles();
            if (files != null) for (File file : files) file.delete();
            toast("APKs guardados apagados");
            showSettings();
        });
        storageCard.addView(clearOutput, Ui.withTop(clearOutput, this, 12));
        page.addView(storageCard, Ui.withTop(storageCard, this, 14));

        LinearLayout aboutCard = Ui.card(this);
        aboutCard.addView(Ui.text(this, "Sobre", 17, Ui.INK, true));
        TextView about = Ui.text(this,
                "Forja de APK v2.0.4\n\n"
                        + "Gera APKs Android a partir de HTML, CSS e JS direto no aparelho: "
                        + "um template WebView enxuto recebe seu conteúdo, nome, ícone e "
                        + "pacote, e sai assinado com assinatura v2 — sem servidor, sem "
                        + "marca d'água e sem enviar seu código para ninguém.",
                14, Ui.MUTED, false);
        aboutCard.addView(about, Ui.withTop(about, this, 8));
        page.addView(aboutCard, Ui.withTop(aboutCard, this, 14));

        setScreen("settings", scrollPage(page), true);
    }

    // ---------- criação e assistente ----------

    private void startSource(String sourceType, boolean quickBuild) {
        Project project = store.create(sourceType);
        switch (sourceType) {
            case Project.SOURCE_URL:
                project.name = "Meu Site";
                break;
            case Project.SOURCE_ZIP:
                project.name = "Meu App ZIP";
                break;
            case Project.SOURCE_FOLDER:
                project.name = "Meu App";
                break;
            default:
                project.name = "Meu App";
        }
        project.packageName = Project.packageFor(project.name);
        if (Project.SOURCE_CODE.equals(sourceType)) {
            try {
                Store.writeText(new File(store.wwwDir(project), "index.html"),
                        Templates.starterHtml(project.name));
            } catch (Exception ignored) {
            }
        }
        store.save();
        current = project;
        if (quickBuild) {
            openProject(project, 2);
        } else if (Project.SOURCE_CODE.equals(sourceType)) {
            openProject(project, 2);
            showEditor();
        } else {
            openProject(project, 2);
            if (Project.SOURCE_ZIP.equals(sourceType)) pickZip();
            else if (Project.SOURCE_HTML.equals(sourceType)) pickHtmlFiles();
            else if (Project.SOURCE_FOLDER.equals(sourceType)) pickFolder();
        }
    }

    private void openProject(Project project, int step) {
        current = project;
        if (!project.keyModeSet) {
            // Projeto da v1 já gerado: mantém a chave do aparelho para o app
            // continuar instalando por cima. Projeto novo usa a exportável.
            project.keyMode = project.builtCount > 0 && KeyManager.deviceKeyExists()
                    ? KeyManager.MODE_DEVICE : KeyManager.MODE_EXPORTABLE;
            project.keyModeSet = true;
            store.save();
        }
        buildLog.clear();
        lastGenerated = project.lastApkName.isEmpty()
                ? null : new File(store.outputDir(), project.lastApkName);
        if (lastGenerated != null && !lastGenerated.exists()) lastGenerated = null;
        showWizard(step);
    }

    private static final String[] STEP_NAMES = {"",
            "Nome, pacote e versão", "Conteúdo do app", "Cores, barras e orientação",
            "Tela de abertura", "Menus de navegação", "Navegação",
            "O que seu app pode usar", "Anúncios", "Compras", "Notificações",
            "Avançado", "Formato, assinatura e exportação", "Revisar e gerar"};
    private static final String[] STEP_SHORT = {"",
            "Info", "Conteúdo", "Tela", "Abertura", "Menus", "WebView", "Permissões",
            "Anúncios", "Compras", "Notificações", "Avançado", "Saída", "Resumo"};

    private void showWizard(int step) {
        wizardStep = step;
        nameInput = packageInput = versionNameInput = versionCodeInput = authorInput = null;
        urlInput = splashTextInput = null;
        themeColorInput = statusColorInput = navColorInput = backgroundColorInput = null;
        darkBgColorInput = menuItemsInput = adTextInput = adUrlInput = null;
        purchaseLabelInput = purchaseUrlInput = reminderTimeInput = null;
        reminderTitleInput = reminderBodyInput = userAgentInput = null;
        customCssInput = customJsInput = blockedDomainsInput = null;

        LinearLayout page = Ui.column(this);
        LinearLayout header = Ui.row(this);
        Button back = Ui.ghostButton(this, "←");
        back.setTextSize(22);
        back.setOnClickListener(v -> {
            collectWizard();
            store.save();
            showProjects();
        });
        header.addView(back);
        LinearLayout titles = Ui.column(this);
        titles.addView(Ui.text(this, current.name, 21, Ui.INK, true));
        titles.addView(Ui.text(this, "Etapa " + step + " de 13 • " + STEP_NAMES[step],
                13, Ui.MUTED, false));
        header.addView(titles, Ui.weight(1));
        Button previewButton = Ui.ghostButton(this, "▶");
        previewButton.setTextSize(18);
        previewButton.setOnClickListener(v -> {
            collectWizard();
            store.save();
            showPreview();
        });
        header.addView(previewButton);
        page.addView(header);

        // barra de progresso das etapas
        LinearLayout progressTrack = Ui.row(this);
        progressTrack.setBackground(Ui.rounded(Ui.CHIP_BG, 4, this));
        View progressFill = new View(this);
        progressFill.setBackground(Ui.rounded(Ui.PRIMARY, 4, this));
        progressTrack.addView(progressFill, new LinearLayout.LayoutParams(
                0, Ui.dp(this, 5), step));
        progressTrack.addView(new View(this), new LinearLayout.LayoutParams(
                0, Ui.dp(this, 5), 13 - step));
        page.addView(progressTrack, Ui.withTop(progressTrack, this, 12));

        // chips das 13 etapas, roláveis como nos prints
        LinearLayout chips = Ui.row(this);
        for (int i = 1; i <= 13; i++) {
            final int target = i;
            TextView chip = Ui.text(this, i + ". " + STEP_SHORT[i], 13,
                    target == step ? Color.WHITE : Ui.MUTED, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
            chip.setBackground(Ui.rounded(
                    target == step ? Ui.PRIMARY : Ui.CHIP_BG, 20, this));
            chip.setOnClickListener(v -> {
                collectWizard();
                store.save();
                showWizard(target);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i > 1) params.leftMargin = Ui.dp(this, 6);
            chips.addView(chip, params);
        }
        HorizontalScrollView chipsScroll = new HorizontalScrollView(this);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        chipsScroll.addView(chips);
        page.addView(chipsScroll, Ui.withTop(chipsScroll, this, 12));

        switch (step) {
            case 1: wizardInfo(page); break;
            case 2: wizardContent(page); break;
            case 3: wizardScreen(page); break;
            case 4: wizardSplash(page); break;
            case 5: wizardMenus(page); break;
            case 6: wizardWebView(page); break;
            case 7: wizardPermissions(page); break;
            case 8: wizardAds(page); break;
            case 9: wizardPurchases(page); break;
            case 10: wizardNotifications(page); break;
            case 11: wizardAdvanced(page); break;
            case 12: wizardOutput(page); break;
            default: wizardBuild(page);
        }

        LinearLayout footer = Ui.row(this);
        if (step > 1) {
            Button previous = Ui.secondaryButton(this, "Voltar");
            previous.setOnClickListener(v -> {
                collectWizard();
                store.save();
                showWizard(step - 1);
            });
            footer.addView(previous, Ui.weight(1));
        }
        if (step < 13) {
            Button next = Ui.primaryButton(this,
                    "Próximo: " + STEP_SHORT[step + 1] + " →");
            next.setOnClickListener(v -> {
                collectWizard();
                store.save();
                showWizard(step + 1);
            });
            LinearLayout.LayoutParams params = Ui.weight(step > 1 ? 2 : 1);
            if (step > 1) params.leftMargin = Ui.dp(this, 10);
            footer.addView(next, params);
        }
        if (footer.getChildCount() > 0) page.addView(footer, Ui.withTop(footer, this, 20));

        setScreen("wizard", scrollPage(page), false);
    }

    private void collectWizard() {
        if (current == null) return;
        if (nameInput != null) {
            String name = nameInput.getText().toString().trim();
            if (!name.isEmpty()) current.name = name;
        }
        if (packageInput != null) {
            current.packageName = packageInput.getText().toString().trim();
        }
        if (versionNameInput != null) {
            String version = versionNameInput.getText().toString().trim();
            if (!version.isEmpty()) current.versionName = version;
        }
        if (versionCodeInput != null) {
            try {
                current.versionCode = Math.max(1,
                        Integer.parseInt(versionCodeInput.getText().toString().trim()));
            } catch (Exception ignored) {
            }
        }
        if (authorInput != null) current.author = authorInput.getText().toString().trim();
        if (urlInput != null) current.url = urlInput.getText().toString().trim();
        if (splashTextInput != null) {
            current.splashText = splashTextInput.getText().toString().trim();
        }
        if (themeColorInput != null) current.themeColor = text(themeColorInput, "#5B3DF5");
        if (statusColorInput != null) current.statusBarColor = text(statusColorInput, "");
        if (navColorInput != null) current.navBarColor = text(navColorInput, "");
        if (backgroundColorInput != null) {
            current.backgroundColor = text(backgroundColorInput, "#FFFFFF");
        }
        if (darkBgColorInput != null) current.darkBgColor = text(darkBgColorInput, "#17122B");
        if (menuItemsInput != null) current.menuItems = menuItemsInput.getText().toString();
        if (adTextInput != null) current.adText = text(adTextInput, "Anúncio");
        if (adUrlInput != null) current.adUrl = text(adUrlInput, "");
        if (purchaseLabelInput != null) {
            current.purchaseLabel = text(purchaseLabelInput, "Comprar");
        }
        if (purchaseUrlInput != null) current.purchaseUrl = text(purchaseUrlInput, "");
        if (reminderTimeInput != null) current.reminderTime = text(reminderTimeInput, "09:00");
        if (reminderTitleInput != null) current.reminderTitle = text(reminderTitleInput, "");
        if (reminderBodyInput != null) current.reminderBody = text(reminderBodyInput, "");
        if (userAgentInput != null) current.userAgent = text(userAgentInput, "");
        if (customCssInput != null) current.customCss = customCssInput.getText().toString();
        if (customJsInput != null) current.customJs = customJsInput.getText().toString();
        if (blockedDomainsInput != null) {
            current.blockedDomains = blockedDomainsInput.getText().toString();
        }
    }

    private String text(EditText input, String fallback) {
        String value = input.getText().toString().trim();
        return value.isEmpty() ? fallback : value;
    }

    private void wizardInfo(LinearLayout page) {
        LinearLayout iconCard = Ui.card(this);
        iconCard.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView preview = new ImageView(this);
        preview.setImageBitmap(IconMaker.make(current, store.iconImageFile(current), Ui.dp(this, 96)));
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(
                Ui.dp(this, 96), Ui.dp(this, 96));
        previewParams.gravity = Gravity.CENTER_HORIZONTAL;
        iconCard.addView(preview, previewParams);
        TextView iconHint = Ui.text(this,
                current.hasIconImage
                        ? "Ícone a partir da sua imagem"
                        : "Ícone gerado das iniciais e da cor. Toque numa cor ou escolha uma imagem.",
                13, Ui.MUTED, false);
        iconHint.setGravity(Gravity.CENTER);
        iconCard.addView(iconHint, Ui.withTop(iconHint, this, 10));

        String[] shapes = {"Arredondado", "Círculo", "Quadrado"};
        String[] shapeValues = {"rounded", "circle", "square"};
        int selectedShape = 0;
        for (int i = 0; i < shapeValues.length; i++) {
            if (shapeValues[i].equals(current.iconShape)) selectedShape = i;
        }
        LinearLayout shapeRow = Ui.segmented(this, shapes, selectedShape, index -> {
            collectWizard();
            current.iconShape = shapeValues[index];
            store.save();
            showWizard(1);
        });
        iconCard.addView(shapeRow, Ui.withTop(shapeRow, this, 14));
        iconCard.addView(colorSwatches(current.iconColor, color -> {
            collectWizard();
            current.iconColor = Ui.hex(color);
            current.hasIconImage = false;
            store.save();
            showWizard(1);
        }), Ui.withTop(iconCard, this, 14));

        LinearLayout iconButtons = Ui.row(this);
        Button pickImage = Ui.secondaryButton(this, "🖼️ Escolher imagem");
        pickImage.setOnClickListener(v -> pickIconImage());
        iconButtons.addView(pickImage, Ui.weight(1));
        if (current.hasIconImage) {
            Button removeImage = Ui.ghostButton(this, "Voltar às iniciais");
            removeImage.setOnClickListener(v -> {
                collectWizard();
                current.hasIconImage = false;
                store.save();
                showWizard(1);
            });
            LinearLayout.LayoutParams params = Ui.weight(1);
            params.leftMargin = Ui.dp(this, 10);
            iconButtons.addView(removeImage, params);
        }
        iconCard.addView(iconButtons, Ui.withTop(iconButtons, this, 14));
        page.addView(iconCard, Ui.withTop(iconCard, this, 16));

        LinearLayout card = Ui.card(this);
        card.addView(Ui.label(this, "Nome do app"));
        nameInput = Ui.input(this, "Ex.: Lista de Compras", current.name);
        card.addView(nameInput, Ui.withTop(nameInput, this, 6));

        TextView packageLabel = Ui.label(this, "Nome do pacote");
        card.addView(packageLabel, Ui.withTop(packageLabel, this, 16));
        packageInput = Ui.input(this, "br.com.forja.meuapp", current.packageName);
        packageInput.setTypeface(Typeface.MONOSPACE);
        card.addView(packageInput, Ui.withTop(packageInput, this, 6));
        TextView packageHint = Ui.text(this,
                "Identidade única do app. Mantenha o mesmo para publicar atualizações por cima.",
                13, Ui.MUTED, false);
        card.addView(packageHint, Ui.withTop(packageHint, this, 6));

        LinearLayout versionRow = Ui.row(this);
        LinearLayout versionNameCol = Ui.column(this);
        versionNameCol.addView(Ui.label(this, "Versão"));
        versionNameInput = Ui.input(this, "1.0.0", current.versionName);
        versionNameCol.addView(versionNameInput, Ui.withTop(versionNameInput, this, 6));
        LinearLayout versionCodeCol = Ui.column(this);
        versionCodeCol.addView(Ui.label(this, "Código da versão"));
        versionCodeInput = Ui.input(this, "1", String.valueOf(current.versionCode));
        versionCodeInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        versionCodeCol.addView(versionCodeInput, Ui.withTop(versionCodeInput, this, 6));
        versionRow.addView(versionNameCol, Ui.weight(1));
        LinearLayout.LayoutParams codeParams = Ui.weight(1);
        codeParams.leftMargin = Ui.dp(this, 10);
        versionRow.addView(versionCodeCol, codeParams);
        card.addView(versionRow, Ui.withTop(versionRow, this, 16));
        TextView versionHint = Ui.text(this,
                "Aumente o código a cada atualização para ela instalar por cima da anterior.",
                13, Ui.MUTED, false);
        card.addView(versionHint, Ui.withTop(versionHint, this, 6));
        Button bump = Ui.secondaryButton(this, "+1 no código da versão");
        bump.setOnClickListener(v -> {
            collectWizard();
            current.versionCode++;
            store.save();
            showWizard(1);
            toast("Código da versão agora é " + current.versionCode);
        });
        card.addView(bump, Ui.withTop(bump, this, 10));

        TextView authorLabel = Ui.label(this, "Autor (opcional, aparece na abertura)");
        card.addView(authorLabel, Ui.withTop(authorLabel, this, 16));
        authorInput = Ui.input(this, "Ex.: seu nome ou estúdio", current.author);
        card.addView(authorInput, Ui.withTop(authorInput, this, 6));
        page.addView(card, Ui.withTop(card, this, 14));

        nameInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (!current.packageEdited && packageInput != null) {
                    updatingPackage = true;
                    packageInput.setText(Project.packageFor(s.toString()));
                    updatingPackage = false;
                }
            }
        });
        packageInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (!updatingPackage) current.packageEdited = true;
            }
        });
    }

    private LinearLayout colorSwatches(String selectedHex,
                                       java.util.function.IntConsumer onPick) {
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER);
        int selected = Ui.parseColor(selectedHex, Ui.PRIMARY);
        for (int color : Ui.PALETTE) {
            View swatch = new View(this);
            GradientDrawable drawable = new GradientDrawable();
            drawable.setShape(GradientDrawable.OVAL);
            drawable.setColor(color);
            if (color == selected) drawable.setStroke(Ui.dp(this, 3), Ui.INK);
            swatch.setBackground(drawable);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    Ui.dp(this, 34), Ui.dp(this, 34));
            params.leftMargin = Ui.dp(this, 4);
            params.rightMargin = Ui.dp(this, 4);
            swatch.setOnClickListener(v -> onPick.accept(color));
            row.addView(swatch, params);
        }
        return row;
    }

    private void wizardContent(LinearLayout page) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "De onde vem o app?", 17, Ui.INK, true));
        String[][] options = {
                {Project.SOURCE_URL, "🌐", "URL do site", "O app abre o endereço, precisa de internet"},
                {Project.SOURCE_ZIP, "📦", "Arquivo ZIP", "Site ou jogo compactado, com index.html"},
                {Project.SOURCE_HTML, "📄", "Arquivos HTML", "Um ou vários arquivos soltos"},
                {Project.SOURCE_FOLDER, "📁", "Pasta", "Uma pasta inteira do aparelho"},
                {Project.SOURCE_CODE, "</>", "Código HTML", "Escrever e editar aqui na Forja"},
                {Project.SOURCE_TEMPLATE, "🧩", "Modelo pronto", "Começar de um modelo da Forja"},
        };
        for (String[] option : options) {
            LinearLayout row = Ui.row(this);
            boolean selected = option[0].equals(current.sourceType);
            row.setBackground(Ui.roundedStroke(
                    selected ? Ui.CHIP_BG : Ui.CARD,
                    selected ? Ui.PRIMARY : Ui.LINE, 14, this));
            row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            row.addView(Ui.text(this, option[1], 20, Ui.PRIMARY, true));
            LinearLayout texts = Ui.column(this);
            texts.addView(Ui.text(this, option[2], 15, Ui.INK, true));
            texts.addView(Ui.text(this, option[3], 13, Ui.MUTED, false));
            LinearLayout.LayoutParams textsParams = Ui.weight(1);
            textsParams.leftMargin = Ui.dp(this, 10);
            row.addView(texts, textsParams);
            if (selected) row.addView(Ui.text(this, "✓", 18, Ui.PRIMARY, true));
            row.setOnClickListener(v -> {
                collectWizard();
                current.sourceType = option[0];
                if (Project.SOURCE_CODE.equals(option[0])
                        && !new File(store.wwwDir(current), "index.html").exists()) {
                    try {
                        Store.writeText(new File(store.wwwDir(current), "index.html"),
                                Templates.starterHtml(current.name));
                    } catch (Exception ignored) {
                    }
                }
                store.save();
                showWizard(2);
            });
            card.addView(row, Ui.withTop(row, this, 8));
        }
        page.addView(card, Ui.withTop(card, this, 16));

        LinearLayout detail = Ui.card(this);
        switch (current.sourceType) {
            case Project.SOURCE_URL: contentUrl(detail); break;
            case Project.SOURCE_ZIP:
                contentImport(detail, "📦 Escolher arquivo ZIP", v -> pickZip());
                break;
            case Project.SOURCE_HTML:
                contentImport(detail, "📄 Escolher arquivos", v -> pickHtmlFiles());
                break;
            case Project.SOURCE_FOLDER:
                contentImport(detail, "📁 Escolher pasta", v -> pickFolder());
                break;
            case Project.SOURCE_TEMPLATE:
                detail.addView(Ui.text(this, "Modelo: " + current.sourceLabel, 16, Ui.INK, true));
                TextView templateHint = Ui.text(this,
                        "O código do modelo já está no projeto. Você pode editar tudo no editor.",
                        14, Ui.MUTED, false);
                detail.addView(templateHint, Ui.withTop(templateHint, this, 6));
                Button editTemplate = Ui.primaryButton(this, "</> Abrir editor de código");
                editTemplate.setOnClickListener(v -> {
                    collectWizard();
                    store.save();
                    showEditor();
                });
                detail.addView(editTemplate, Ui.withTop(editTemplate, this, 14));
                addContentStats(detail);
                break;
            default:
                detail.addView(Ui.text(this, "Código do app", 16, Ui.INK, true));
                TextView codeHint = Ui.text(this,
                        "Editor com cores, desfazer/refazer, busca e prévia ao vivo.",
                        14, Ui.MUTED, false);
                detail.addView(codeHint, Ui.withTop(codeHint, this, 6));
                LinearLayout codeButtons = Ui.row(this);
                Button editCode = Ui.primaryButton(this, "</> Editar código");
                editCode.setOnClickListener(v -> {
                    collectWizard();
                    store.save();
                    showEditor();
                });
                Button previewCode = Ui.secondaryButton(this, "👁️ Prévia");
                previewCode.setOnClickListener(v -> {
                    collectWizard();
                    store.save();
                    showPreview();
                });
                codeButtons.addView(editCode, Ui.weight(1));
                LinearLayout.LayoutParams previewParams = Ui.weight(1);
                previewParams.leftMargin = Ui.dp(this, 10);
                codeButtons.addView(previewCode, previewParams);
                detail.addView(codeButtons, Ui.withTop(codeButtons, this, 14));
                addContentStats(detail);
        }
        page.addView(detail, Ui.withTop(detail, this, 14));
    }

    private void contentUrl(LinearLayout detail) {
        detail.addView(Ui.text(this, "Endereço do site", 16, Ui.INK, true));
        urlInput = Ui.input(this, "https://meusite.com", current.url);
        urlInput.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_URI);
        detail.addView(urlInput, Ui.withTop(urlInput, this, 10));
        TextView hint = Ui.text(this,
                "O app abre este endereço em tela cheia. Sem https:// eu completo para você.",
                13, Ui.MUTED, false);
        detail.addView(hint, Ui.withTop(hint, this, 8));
        Button preview = Ui.secondaryButton(this, "👁️ Testar endereço");
        preview.setOnClickListener(v -> {
            collectWizard();
            store.save();
            showPreview();
        });
        detail.addView(preview, Ui.withTop(preview, this, 12));
    }

    private void contentImport(LinearLayout detail, String buttonLabel,
                               View.OnClickListener action) {
        detail.addView(Ui.text(this, "Conteúdo importado", 16, Ui.INK, true));
        Button pick = Ui.primaryButton(this, buttonLabel);
        pick.setOnClickListener(action);
        detail.addView(pick, Ui.withTop(pick, this, 12));
        addContentStats(detail);
    }

    private void addContentStats(LinearLayout detail) {
        Importer.Stats stats = Importer.stats(store.wwwDir(current));
        TextView text;
        String space = "\nEspaço livre no celular: "
                + Store.formatSize(Importer.freeBytes(store.wwwDir(current)))
                + " (sem limite fixo: cabe o que o aparelho aguentar)";
        if (stats.files == 0) {
            text = Ui.text(this, "Nenhum arquivo importado ainda." + space, 14, Ui.MUTED, false);
        } else {
            text = Ui.text(this,
                    stats.files + " arquivo(s) • " + Store.formatSize(stats.bytes)
                            + (current.sourceLabel.isEmpty() ? "" : "\nOrigem: " + current.sourceLabel)
                            + space,
                    14, Ui.INK, false);
        }
        detail.addView(text, Ui.withTop(text, this, 12));

        if (stats.htmlFiles.size() > 1) {
            TextView entryLabel = Ui.label(this, "Página inicial");
            detail.addView(entryLabel, Ui.withTop(entryLabel, this, 14));
            Spinner spinner = new Spinner(this);
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                    android.R.layout.simple_spinner_dropdown_item, stats.htmlFiles);
            spinner.setAdapter(adapter);
            int selected = stats.htmlFiles.indexOf(current.entry);
            spinner.setSelection(selected >= 0 ? selected : 0);
            spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(android.widget.AdapterView<?> parent, View view,
                                           int position, long id) {
                    current.entry = stats.htmlFiles.get(position);
                    store.save();
                }

                @Override
                public void onNothingSelected(android.widget.AdapterView<?> parent) {
                }
            });
            detail.addView(spinner, Ui.withTop(spinner, this, 6));
        } else if (stats.entry != null) {
            current.entry = stats.entry;
            TextView entryText = Ui.text(this, "Página inicial: " + stats.entry,
                    14, Ui.SUCCESS, true);
            detail.addView(entryText, Ui.withTop(entryText, this, 8));
        } else if (stats.files > 0) {
            TextView warn = Ui.text(this,
                    "⚠️ Não achei nenhum arquivo .html. O app precisa de uma página inicial.",
                    14, Ui.ERROR, true);
            detail.addView(warn, Ui.withTop(warn, this, 8));
        }

        if (stats.files > 0) {
            Button preview = Ui.secondaryButton(this, "👁️ Ver prévia do conteúdo");
            preview.setOnClickListener(v -> {
                collectWizard();
                store.save();
                showPreview();
            });
            detail.addView(preview, Ui.withTop(preview, this, 12));
        }
    }

    // ---------- etapa 3: tela ----------

    private LinearLayout colorRow(String label, String hex, String hint,
                                  java.util.function.Consumer<EditText> bind,
                                  java.util.function.Consumer<String> onPick) {
        LinearLayout column = Ui.column(this);
        column.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        LinearLayout row = Ui.row(this);
        row.addView(Ui.text(this, label, 16, Ui.INK, false), Ui.weight(1));
        EditText input = Ui.input(this, "#RRGGBB", hex);
        input.setSingleLine(true);
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                Ui.dp(this, 118), LinearLayout.LayoutParams.WRAP_CONTENT);
        row.addView(input, inputParams);
        View swatch = new View(this);
        swatch.setBackground(Ui.rounded(Ui.parseColor(hex, Ui.PRIMARY), 16, this));
        LinearLayout.LayoutParams swatchParams = new LinearLayout.LayoutParams(
                Ui.dp(this, 34), Ui.dp(this, 34));
        swatchParams.leftMargin = Ui.dp(this, 10);
        row.addView(swatch, swatchParams);
        column.addView(row);
        if (hint != null) {
            column.addView(Ui.text(this, hint, 13, Ui.MUTED, false),
                    Ui.withTop(column, this, 4));
        }
        column.addView(colorSwatches(hex, color -> {
            collectWizard();
            onPick.accept(Ui.hex(color));
            store.save();
            showWizard(wizardStep);
        }), Ui.withTop(column, this, 8));
        bind.accept(input);
        return column;
    }

    private void wizardScreen(LinearLayout page) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Tela", 19, Ui.INK, true));
        card.addView(colorRow("Tema / cor de destaque", current.themeColor, null,
                input -> themeColorInput = input,
                hex -> current.themeColor = hex));
        card.addView(colorRow("Cor da barra de status", current.statusBarColor,
                "Vazio usa a cor do tema.",
                input -> statusColorInput = input,
                hex -> current.statusBarColor = hex));
        card.addView(colorRow("Cor da barra de navegação", current.navBarColor,
                "Vazio usa a cor de fundo.",
                input -> navColorInput = input,
                hex -> current.navBarColor = hex));
        card.addView(colorRow("Cor de fundo", current.backgroundColor, null,
                input -> backgroundColorInput = input,
                hex -> current.backgroundColor = hex));
        card.addView(Ui.toggleRow(this, "Fundo diferente no modo escuro",
                "Usado quando o celular está no tema escuro", current.darkBackground,
                value -> {
                    collectWizard();
                    current.darkBackground = value;
                    store.save();
                    showWizard(3);
                }));
        if (current.darkBackground) {
            card.addView(colorRow("Cor de fundo escura", current.darkBgColor, null,
                    input -> darkBgColorInput = input,
                    hex -> current.darkBgColor = hex));
        }

        String[] orientations = {"Seguir o sistema", "Retrato", "Paisagem", "Automática"};
        int[] orientationValues = {2, 1, 0, -1};
        int selectedOrientation = 3;
        for (int i = 0; i < orientationValues.length; i++) {
            if (orientationValues[i] == current.orientation) selectedOrientation = i;
        }
        card.addView(Ui.dropdownRow(this, "Orientação", orientations, selectedOrientation,
                index -> {
                    collectWizard();
                    current.orientation = orientationValues[index];
                    store.save();
                }));
        card.addView(Ui.toggleRow(this, "Tela cheia",
                "Ocultar barras de status e navegação (ótimo para jogos)",
                current.fullscreen, value -> {
                    current.fullscreen = value;
                    store.save();
                }));
        card.addView(Ui.toggleRow(this, "Ocultar só a barra de status",
                "Os botões voltar e início continuam. Deslize para baixo para ver a barra.",
                current.hideStatusBar, value -> {
                    current.hideStatusBar = value;
                    store.save();
                }));
        String[] darkModes = {"Desativado", "Ativado", "Automático"};
        String[] darkValues = {"off", "on", "auto"};
        int selectedDark = 0;
        for (int i = 0; i < darkValues.length; i++) {
            if (darkValues[i].equals(current.darkMode)) selectedDark = i;
        }
        card.addView(Ui.dropdownRow(this, "Modo escuro", darkModes, selectedDark, index -> {
            collectWizard();
            current.darkMode = darkValues[index];
            store.save();
        }));
        card.addView(Ui.toggleRow(this, "Barra de progresso de carregamento",
                "Linha fina no topo enquanto a página carrega", current.progressBar,
                value -> {
                    current.progressBar = value;
                    store.save();
                }));
        page.addView(card, Ui.withTop(card, this, 16));

        LinearLayout barsCard = Ui.card(this);
        barsCard.addView(Ui.text(this, "Barras do sistema", 17, Ui.INK, true));
        barsCard.addView(Ui.sliderRow(this, "Opacidade da barra de status",
                current.statusOpacity, 0, 100, "%", value -> {
                    current.statusOpacity = value;
                    store.save();
                }));
        String[] iconStyles = {"Automático", "Ícones claros", "Ícones escuros"};
        String[] iconValues = {"auto", "light", "dark"};
        barsCard.addView(Ui.dropdownRow(this, "Ícones da barra de status", iconStyles,
                indexOf(iconValues, current.statusIcons), index -> {
                    collectWizard();
                    current.statusIcons = iconValues[index];
                    store.save();
                }));
        barsCard.addView(Ui.sliderRow(this, "Opacidade da barra de navegação",
                current.navOpacity, 0, 100, "%", value -> {
                    current.navOpacity = value;
                    store.save();
                }));
        barsCard.addView(Ui.dropdownRow(this, "Ícones da barra de navegação", iconStyles,
                indexOf(iconValues, current.navIcons), index -> {
                    collectWizard();
                    current.navIcons = iconValues[index];
                    store.save();
                }));
        barsCard.addView(Ui.toggleRow(this, "Usar a área do recorte da câmera",
                "Desenhar dentro do notch em telas de ponta a ponta", current.cutout,
                value -> {
                    current.cutout = value;
                    store.save();
                }));
        barsCard.addView(Ui.toggleRow(this, "Manter tela ligada",
                "Não apaga a tela enquanto o app estiver aberto", current.keepAwake,
                value -> {
                    current.keepAwake = value;
                    store.save();
                }));
        page.addView(barsCard, Ui.withTop(barsCard, this, 14));
    }

    private int indexOf(String[] values, String wanted) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(wanted)) return i;
        }
        return 0;
    }

    // ---------- etapa 4: abertura ----------

    private void wizardSplash(LinearLayout page) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Abertura", 19, Ui.INK, true));
        card.addView(Ui.toggleRow(this, "Tela de abertura",
                "Mostra nome e cor enquanto o app carrega", current.splash, value -> {
                    current.splash = value;
                    store.save();
                }));
        card.addView(Ui.sliderRow(this, "Tempo mínimo da abertura",
                current.splashMs, 0, 4000, " ms", value -> {
                    current.splashMs = value;
                    store.save();
                }));
        TextView label = Ui.label(this, "Texto da abertura");
        card.addView(label, Ui.withTop(label, this, 10));
        splashTextInput = Ui.input(this, current.name, current.splashText);
        card.addView(splashTextInput, Ui.withTop(splashTextInput, this, 6));
        card.addView(Ui.toggleRow(this, "Mostrar nome na abertura",
                "Desligue para mostrar só a imagem/iniciais", current.splashShowName,
                value -> {
                    current.splashShowName = value;
                    store.save();
                }));
        TextView colorLabel = Ui.label(this, "Cor da abertura");
        card.addView(colorLabel, Ui.withTop(colorLabel, this, 10));
        card.addView(colorSwatches(current.splashColor, color -> {
            collectWizard();
            current.splashColor = Ui.hex(color);
            store.save();
            showWizard(4);
        }), Ui.withTop(card, this, 10));

        LinearLayout imageRow = Ui.row(this);
        Button pickImage = Ui.secondaryButton(this, current.hasSplashImage
                ? "Trocar imagem da abertura" : "Usar imagem na abertura");
        pickImage.setOnClickListener(v -> {
            collectWizard();
            store.save();
            pickSplashImage();
        });
        imageRow.addView(pickImage, Ui.weight(1));
        if (current.hasSplashImage) {
            Button removeImage = Ui.ghostButton(this, "Remover");
            removeImage.setOnClickListener(v -> {
                current.hasSplashImage = false;
                store.splashImageFile(current).delete();
                store.save();
                showWizard(4);
            });
            imageRow.addView(removeImage);
        }
        card.addView(imageRow, Ui.withTop(imageRow, this, 14));

        LinearLayout preview = Ui.column(this);
        preview.setGravity(Gravity.CENTER);
        preview.setBackground(Ui.rounded(
                Ui.parseColor(current.splashColor, Ui.PRIMARY), 16, this));
        preview.setPadding(Ui.dp(this, 16), Ui.dp(this, 22), Ui.dp(this, 16), Ui.dp(this, 22));
        if (current.hasSplashImage && store.splashImageFile(current).exists()) {
            Bitmap bitmap = BitmapFactory.decodeFile(
                    store.splashImageFile(current).getAbsolutePath());
            if (bitmap != null) {
                ImageView image = new ImageView(this);
                image.setImageBitmap(bitmap);
                image.setAdjustViewBounds(true);
                preview.addView(image, new LinearLayout.LayoutParams(
                        Ui.dp(this, 110), Ui.dp(this, 110)));
            }
        } else {
            TextView initials = Ui.text(this, current.initials(), 34, Color.WHITE, true);
            initials.setGravity(Gravity.CENTER);
            preview.addView(initials);
        }
        if (current.splashShowName) {
            TextView splashName = Ui.text(this,
                    current.splashText.isEmpty() ? current.name : current.splashText,
                    18, Color.WHITE, true);
            splashName.setGravity(Gravity.CENTER);
            preview.addView(splashName, Ui.withTop(splashName, this, 6));
        }
        card.addView(preview, Ui.withTop(preview, this, 14));
        page.addView(card, Ui.withTop(card, this, 16));
    }

    // ---------- etapa 5: menus ----------

    private void wizardMenus(LinearLayout page) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Menus", 19, Ui.INK, true));
        String[] types = {"Nenhum", "Barra inferior", "Menu lateral (☰)"};
        String[] values = {"none", "bottom", "drawer"};
        card.addView(Ui.dropdownRow(this, "Tipo de menu", types,
                indexOf(values, current.menuType), index -> {
                    collectWizard();
                    current.menuType = values[index];
                    store.save();
                    showWizard(5);
                }));
        if (!"none".equals(current.menuType)) {
            TextView label = Ui.label(this, "Itens do menu (um por linha)");
            card.addView(label, Ui.withTop(label, this, 12));
            menuItemsInput = Ui.input(this,
                    "Início | #home\nRecarregar | #reload", current.menuItems);
            menuItemsInput.setMinLines(4);
            menuItemsInput.setGravity(Gravity.TOP);
            card.addView(menuItemsInput, Ui.withTop(menuItemsInput, this, 6));
            TextView hint = Ui.text(this,
                    "Formato: Nome | destino. Destinos especiais: #home (página inicial), "
                            + "#reload (recarregar), #back (voltar). Também aceita um arquivo "
                            + "do app (ex.: ajuda.html) ou um endereço https://...",
                    13, Ui.MUTED, false);
            card.addView(hint, Ui.withTop(hint, this, 8));
        } else {
            TextView hint = Ui.text(this,
                    "Sem menu nativo: seu HTML controla toda a navegação. "
                            + "A barra inferior e o menu lateral aparecem por cima do conteúdo.",
                    14, Ui.MUTED, false);
            card.addView(hint, Ui.withTop(hint, this, 10));
        }
        page.addView(card, Ui.withTop(card, this, 16));
    }

    // ---------- etapa 6: webview ----------

    private void wizardWebView(LinearLayout page) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "WebView", 19, Ui.INK, true));
        card.addView(Ui.toggleRow(this, "Puxar para atualizar",
                "Arraste de cima para baixo no topo da página para recarregar",
                current.pullRefresh, value -> {
                    current.pullRefresh = value;
                    store.save();
                }));
        card.addView(Ui.toggleRow(this, "Ocultar a barra de rolagem",
                "As páginas continuam rolando; só a barra fica oculta",
                current.hideScrollbar, value -> {
                    current.hideScrollbar = value;
                    store.save();
                }));
        card.addView(Ui.toggleRow(this, "Pinçar para dar zoom",
                "Ampliar a página com dois dedos", current.zoom, value -> {
                    current.zoom = value;
                    store.save();
                }));
        String[] externalOptions = {"Abrir no navegador", "Abrir dentro do app"};
        String[] externalValues = {"browser", "inside"};
        card.addView(Ui.dropdownRow(this, "Links externos", externalOptions,
                indexOf(externalValues, current.externalMode), index -> {
                    collectWizard();
                    current.externalMode = externalValues[index];
                    current.externalLinks = index == 0;
                    store.save();
                }));
        card.addView(Ui.toggleRow(this, "Pressione Voltar duas vezes para sair",
                "Evita fechar o app sem querer", current.backTwice, value -> {
                    current.backTwice = value;
                    store.save();
                }));
        card.addView(Ui.toggleRow(this, "Deslizar da borda para voltar/avançar",
                "Deslize da borda da tela para navegar pelo histórico",
                current.edgeSwipe, value -> {
                    current.edgeSwipe = value;
                    store.save();
                }));
        card.addView(Ui.toggleRow(this, "Página offline",
                "Tela amigável para tentar de novo quando não há conexão",
                current.offlinePage, value -> {
                    current.offlinePage = value;
                    store.save();
                }));
        String[] cacheOptions = {"Normal", "Sem cache", "Cache primeiro"};
        String[] cacheValues = {"normal", "no", "cacheElse"};
        card.addView(Ui.dropdownRow(this, "Cache", cacheOptions,
                indexOf(cacheValues, current.cacheMode), index -> {
                    collectWizard();
                    current.cacheMode = cacheValues[index];
                    store.save();
                }));
        card.addView(Ui.sliderRow(this, "Tamanho do texto",
                current.textZoom, 50, 200, "%", value -> {
                    current.textZoom = value;
                    store.save();
                }));
        card.addView(Ui.toggleRow(this, "Modo computador",
                "Pede a versão desktop dos sites", current.desktop, value -> {
                    current.desktop = value;
                    store.save();
                }));
        page.addView(card, Ui.withTop(card, this, 16));
    }

    // ---------- etapa 7: permissões ----------

    private void wizardPermissions(LinearLayout page) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Permissões", 19, Ui.INK, true));
        TextView intro = Ui.text(this,
                "Só as permissões selecionadas são adicionadas ao APK. Os usuários são "
                        + "solicitados em tempo de execução quando sua página precisar delas.",
                14, Ui.MUTED, false);
        card.addView(intro, Ui.withTop(intro, this, 6));
        card.addView(Ui.toggleRow(this, "Pedir na primeira abertura",
                "Pedir as permissões selecionadas (câmera, localização, notificações...) "
                        + "quando o app abrir pela primeira vez",
                current.askFirstOpen, value -> {
                    current.askFirstOpen = value;
                    store.save();
                }));
        java.util.Set<String> selected = Permissions.selectedKeys(current);
        for (Permissions.Item item : Permissions.all()) {
            card.addView(Ui.checkRow(this, item.label, item.description,
                    selected.contains(item.key), checked -> {
                        Permissions.setSelected(current, item.key, checked);
                        store.save();
                    }));
        }
        page.addView(card, Ui.withTop(card, this, 16));
    }

    // ---------- etapa 8: anúncios ----------

    private void wizardAds(LinearLayout page) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Anúncios", 19, Ui.INK, true));
        TextView intro = Ui.text(this,
                "Banner próprio: uma faixa com seu texto e link (sua loja, seu Pix, "
                        + "outro app seu). Anúncios de rede como AdMob exigem conta no "
                        + "Google e o SDK deles dentro do projeto — para isso, exporte o "
                        + "projeto Gradle na etapa 12 e adicione o SDK no Android Studio.",
                14, Ui.MUTED, false);
        card.addView(intro, Ui.withTop(intro, this, 6));
        card.addView(Ui.toggleRow(this, "Mostrar banner próprio",
                "Faixa fixa no topo ou no rodapé do app", current.adEnabled, value -> {
                    collectWizard();
                    current.adEnabled = value;
                    store.save();
                    showWizard(8);
                }));
        if (current.adEnabled) {
            TextView textLabel = Ui.label(this, "Texto do banner");
            card.addView(textLabel, Ui.withTop(textLabel, this, 12));
            adTextInput = Ui.input(this, "Conheça minha loja", current.adText);
            card.addView(adTextInput, Ui.withTop(adTextInput, this, 6));
            TextView urlLabel = Ui.label(this, "Link ao tocar");
            card.addView(urlLabel, Ui.withTop(urlLabel, this, 12));
            adUrlInput = Ui.input(this, "https://...", current.adUrl);
            card.addView(adUrlInput, Ui.withTop(adUrlInput, this, 6));
            String[] positions = {"Rodapé", "Topo"};
            String[] positionValues = {"bottom", "top"};
            card.addView(Ui.dropdownRow(this, "Posição", positions,
                    indexOf(positionValues, current.adPosition), index -> {
                        collectWizard();
                        current.adPosition = positionValues[index];
                        store.save();
                    }));
        }
        page.addView(card, Ui.withTop(card, this, 16));
    }

    // ---------- etapa 9: compras ----------

    private void wizardPurchases(LinearLayout page) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Compras", 19, Ui.INK, true));
        TextView intro = Ui.text(this,
                "Botão de compra externo: um botão flutuante que abre seu link de "
                        + "pagamento (Pix, Mercado Pago, sua loja). Compras dentro do app "
                        + "pela Google Play exigem conta de desenvolvedor e produtos "
                        + "cadastrados no Play Console — o caminho é o projeto Gradle "
                        + "da etapa 12 com o Play Billing.",
                14, Ui.MUTED, false);
        card.addView(intro, Ui.withTop(intro, this, 6));
        card.addView(Ui.toggleRow(this, "Mostrar botão de compra",
                "Botão flutuante no canto inferior do app", current.purchaseEnabled,
                value -> {
                    collectWizard();
                    current.purchaseEnabled = value;
                    store.save();
                    showWizard(9);
                }));
        if (current.purchaseEnabled) {
            TextView labelLabel = Ui.label(this, "Texto do botão");
            card.addView(labelLabel, Ui.withTop(labelLabel, this, 12));
            purchaseLabelInput = Ui.input(this, "Comprar", current.purchaseLabel);
            card.addView(purchaseLabelInput, Ui.withTop(purchaseLabelInput, this, 6));
            TextView urlLabel = Ui.label(this, "Link de pagamento");
            card.addView(urlLabel, Ui.withTop(urlLabel, this, 12));
            purchaseUrlInput = Ui.input(this, "https://...", current.purchaseUrl);
            card.addView(purchaseUrlInput, Ui.withTop(purchaseUrlInput, this, 6));
        }
        page.addView(card, Ui.withTop(card, this, 16));
    }

    // ---------- etapa 10: notificações ----------

    private void wizardNotifications(LinearLayout page) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Notificações", 19, Ui.INK, true));
        TextView intro = Ui.text(this,
                "Seu HTML pode disparar notificações com Forja.notify(título, texto) "
                        + "e você pode agendar um lembrete diário que sobrevive a "
                        + "reinicializações do aparelho.",
                14, Ui.MUTED, false);
        card.addView(intro, Ui.withTop(intro, this, 6));
        card.addView(Ui.toggleRow(this, "Notificações pelo HTML",
                "Adiciona a permissão e a ponte Forja.notify ao app",
                current.notifyEnabled, value -> {
                    current.notifyEnabled = value;
                    store.save();
                }));
        card.addView(Ui.toggleRow(this, "Lembrete diário",
                "Notificação todo dia no horário escolhido", current.reminderEnabled,
                value -> {
                    collectWizard();
                    current.reminderEnabled = value;
                    store.save();
                    showWizard(10);
                }));
        if (current.reminderEnabled) {
            TextView timeLabel = Ui.label(this, "Horário (HH:MM)");
            card.addView(timeLabel, Ui.withTop(timeLabel, this, 12));
            reminderTimeInput = Ui.input(this, "09:00", current.reminderTime);
            card.addView(reminderTimeInput, Ui.withTop(reminderTimeInput, this, 6));
            TextView titleLabel = Ui.label(this, "Título do lembrete");
            card.addView(titleLabel, Ui.withTop(titleLabel, this, 12));
            reminderTitleInput = Ui.input(this, current.name, current.reminderTitle);
            card.addView(reminderTitleInput, Ui.withTop(reminderTitleInput, this, 6));
            TextView bodyLabel = Ui.label(this, "Texto do lembrete");
            card.addView(bodyLabel, Ui.withTop(bodyLabel, this, 12));
            reminderBodyInput = Ui.input(this, "Hora de jogar!", current.reminderBody);
            card.addView(reminderBodyInput, Ui.withTop(reminderBodyInput, this, 6));
            TextView hint = Ui.text(this,
                    "Para o horário exato, marque também \"Lembretes no horário exato\" "
                            + "na etapa 7. Sem ele, o Android pode atrasar alguns minutos.",
                    13, Ui.MUTED, false);
            card.addView(hint, Ui.withTop(hint, this, 10));
        }
        page.addView(card, Ui.withTop(card, this, 16));
    }

    // ---------- etapa 11: avançado ----------

    private void wizardAdvanced(LinearLayout page) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Avançado", 19, Ui.INK, true));
        TextView uaLabel = Ui.label(this, "User-Agent personalizado");
        card.addView(uaLabel, Ui.withTop(uaLabel, this, 12));
        userAgentInput = Ui.input(this, "Vazio usa o padrão", current.userAgent);
        card.addView(userAgentInput, Ui.withTop(userAgentInput, this, 6));
        TextView cssLabel = Ui.label(this, "CSS injetado em toda página");
        card.addView(cssLabel, Ui.withTop(cssLabel, this, 14));
        customCssInput = Ui.input(this, "body { background: #000; }", current.customCss);
        customCssInput.setMinLines(3);
        customCssInput.setGravity(Gravity.TOP);
        customCssInput.setTypeface(Typeface.MONOSPACE);
        card.addView(customCssInput, Ui.withTop(customCssInput, this, 6));
        TextView jsLabel = Ui.label(this, "JavaScript injetado ao carregar");
        card.addView(jsLabel, Ui.withTop(jsLabel, this, 14));
        customJsInput = Ui.input(this, "console.log('oi')", current.customJs);
        customJsInput.setMinLines(3);
        customJsInput.setGravity(Gravity.TOP);
        customJsInput.setTypeface(Typeface.MONOSPACE);
        card.addView(customJsInput, Ui.withTop(customJsInput, this, 6));
        TextView blockedLabel = Ui.label(this, "Domínios bloqueados (um por linha)");
        card.addView(blockedLabel, Ui.withTop(blockedLabel, this, 14));
        blockedDomainsInput = Ui.input(this, "anuncios.exemplo.com", current.blockedDomains);
        blockedDomainsInput.setMinLines(2);
        blockedDomainsInput.setGravity(Gravity.TOP);
        card.addView(blockedDomainsInput, Ui.withTop(blockedDomainsInput, this, 6));
        card.addView(Ui.toggleRow(this, "Permitir HTTP sem criptografia",
                "Necessário para sites http:// antigos", current.cleartext, value -> {
                    current.cleartext = value;
                    store.save();
                }));
        card.addView(Ui.toggleRow(this, "Permitir backup do app",
                "O Android pode incluir os dados no backup automático",
                current.allowBackup, value -> {
                    current.allowBackup = value;
                    store.save();
                }));
        card.addView(Ui.toggleRow(this, "Aceleração por hardware",
                "WebGL e animações mais lisos (recomendado para jogos)",
                current.hardwareAccel, value -> {
                    current.hardwareAccel = value;
                    store.save();
                }));
        card.addView(Ui.toggleRow(this, "Ponte JavaScript Forja/FreeApp",
                "window.Forja com notify, vibrate, toast, share, biometric e getSteps",
                current.injectBridge, value -> {
                    current.injectBridge = value;
                    store.save();
                }));
        page.addView(card, Ui.withTop(card, this, 16));
    }

    // ---------- etapa 12: saída ----------

    private void wizardOutput(LinearLayout page) {
        LinearLayout formatCard = Ui.card(this);
        formatCard.addView(Ui.text(this, "Saída", 19, Ui.INK, true));
        TextView formatLabel = Ui.label(this, "Formato");
        formatCard.addView(formatLabel, Ui.withTop(formatLabel, this, 10));
        LinearLayout formats = Ui.row(this);
        LinearLayout apkOption = Ui.column(this);
        apkOption.setBackground(Ui.rounded(Ui.CHIP_BG, 14, this));
        apkOption.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        apkOption.addView(Ui.text(this, "APK", 17, Ui.PRIMARY_DARK, true));
        apkOption.addView(Ui.text(this, "Instale e compartilhe diretamente",
                13, Ui.MUTED, false));
        formats.addView(apkOption, Ui.weight(1));
        LinearLayout gradleOption = Ui.column(this);
        gradleOption.setBackground(Ui.rounded(Color.WHITE, 14, this));
        gradleOption.setPadding(Ui.dp(this, 14), Ui.dp(this, 12),
                Ui.dp(this, 14), Ui.dp(this, 12));
        gradleOption.addView(Ui.text(this, "Projeto Gradle (.zip)", 17, Ui.INK, true));
        gradleOption.addView(Ui.text(this,
                "Código completo para gerar AAB e publicar na Google Play",
                13, Ui.MUTED, false));
        gradleOption.setOnClickListener(v -> exportGradleProject());
        LinearLayout.LayoutParams gradleParams = Ui.weight(1);
        gradleParams.leftMargin = Ui.dp(this, 10);
        formats.addView(gradleOption, gradleParams);
        formatCard.addView(formats, Ui.withTop(formats, this, 8));
        formatCard.addView(Ui.toggleRow(this, "Aumentar código de versão automaticamente",
                "Cada build recebe um número maior para que as atualizações sejam instaladas",
                current.autoVersionCode, value -> {
                    current.autoVersionCode = value;
                    store.save();
                }));
        page.addView(formatCard, Ui.withTop(formatCard, this, 16));

        LinearLayout keyCard = Ui.card(this);
        keyCard.addView(Ui.text(this, "Chave de assinatura", 17, Ui.INK, true));
        String[] keyOptions = {"Chave exportável (recomendada)", "Chave deste aparelho"};
        String[] keyValues = {KeyManager.MODE_EXPORTABLE, KeyManager.MODE_DEVICE};
        keyCard.addView(Ui.dropdownRow(this, "Assinar com", keyOptions,
                indexOf(keyValues, current.keyMode), index -> {
                    collectWizard();
                    current.keyMode = keyValues[index];
                    current.keyModeSet = true;
                    store.save();
                    showWizard(12);
                }));
        TextView keyHint = Ui.text(this, KeyManager.MODE_DEVICE.equals(current.keyMode)
                ? "A chave fica no cofre do Android deste celular e não pode ser "
                        + "exportada. Se desinstalar a Forja, ela some e os apps gerados "
                        + "não atualizam por cima. Era o modo da v1."
                : "A chave fica em arquivo privado da Forja e pode ser salva com senha "
                        + "para backup ou para usar em outro celular, mantendo as "
                        + "atualizações por cima.",
                14, Ui.MUTED, false);
        keyCard.addView(keyHint, Ui.withTop(keyHint, this, 6));
        TextView fingerprint = Ui.text(this,
                "SHA-256\n" + KeyManager.fingerprint(this, current.keyMode),
                12, Ui.MUTED, false);
        fingerprint.setTypeface(Typeface.MONOSPACE);
        keyCard.addView(fingerprint, Ui.withTop(fingerprint, this, 10));
        if (KeyManager.MODE_EXPORTABLE.equals(current.keyMode)) {
            Button exportKey = Ui.secondaryButton(this, "Salvar arquivo da chave (.p12)");
            exportKey.setOnClickListener(v -> askKeyPassword(true));
            keyCard.addView(exportKey, Ui.withTop(exportKey, this, 12));
            Button importKey = Ui.secondaryButton(this, "Importar chave (.p12)");
            importKey.setOnClickListener(v -> askKeyPassword(false));
            keyCard.addView(importKey, Ui.withTop(importKey, this, 10));
        }
        Button exportCert = Ui.secondaryButton(this, "Certificado (.pem)");
        exportCert.setOnClickListener(v -> exportCertificate());
        keyCard.addView(exportCert, Ui.withTop(exportCert, this, 10));
        page.addView(keyCard, Ui.withTop(keyCard, this, 14));

        LinearLayout gradleCard = Ui.card(this);
        TextView gradleText = Ui.text(this,
                "Receba um projeto Gradle completo com seus arquivos web, código do "
                        + "runtime e configurações. Gere AABs para o Google Play, adicione "
                        + "plugins ou personalize o código nativo.",
                14, Ui.MUTED, false);
        gradleCard.addView(gradleText);
        Button exportGradle = Ui.secondaryButton(this, "Exportar projeto (.zip)");
        exportGradle.setOnClickListener(v -> exportGradleProject());
        gradleCard.addView(exportGradle, Ui.withTop(exportGradle, this, 12));
        page.addView(gradleCard, Ui.withTop(gradleCard, this, 14));
    }

    private List<String> validate(Project project) {
        List<String> errors = new ArrayList<>();
        if (project.name.trim().isEmpty()) errors.add("Dê um nome ao app (passo 1).");
        if (!Project.isValidPackage(project.packageName)) {
            errors.add("Pacote inválido: use letras minúsculas e pontos, "
                    + "ex.: br.com.forja.meuapp (passo 1).");
        }
        if (project.versionCode < 1) errors.add("O código da versão precisa ser 1 ou mais.");
        if (Project.SOURCE_URL.equals(project.sourceType)) {
            String url = normalizedUrl(project.url);
            if (url == null) errors.add("Informe um endereço válido, ex.: https://meusite.com (passo 2).");
        } else {
            Importer.Stats stats = Importer.stats(store.wwwDir(project));
            if (stats.files == 0) {
                errors.add("Nenhum conteúdo importado ainda (passo 2).");
            } else if (stats.entry == null) {
                errors.add("Não achei uma página .html no conteúdo (passo 2).");
            } else if (!new File(store.wwwDir(project), project.entry).exists()) {
                errors.add("A página inicial escolhida não existe mais: " + project.entry);
            }
        }
        return errors;
    }

    private String normalizedUrl(String url) {
        if (url == null) return null;
        String value = url.trim();
        if (value.isEmpty() || value.contains(" ")) return null;
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            value = "https://" + value;
        }
        String host = Uri.parse(value).getHost();
        if (host == null || !host.contains(".")) return null;
        return value;
    }

    private void addSummaryRow(LinearLayout table, String label, String value) {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));
        TextView labelView = Ui.text(this, label, 15, Ui.MUTED, false);
        row.addView(labelView, new LinearLayout.LayoutParams(
                Ui.dp(this, 118), LinearLayout.LayoutParams.WRAP_CONTENT));
        row.addView(Ui.text(this, value, 15, Ui.INK, false), Ui.weight(1));
        table.addView(row);
    }

    private void wizardBuild(LinearLayout page) {
        TextView title = Ui.text(this, "Resumo", 22, Ui.INK, true);
        page.addView(title, Ui.withTop(title, this, 16));

        LinearLayout summary = Ui.card(this);
        LinearLayout row = Ui.row(this);
        ImageView icon = new ImageView(this);
        icon.setImageBitmap(IconMaker.make(current, store.iconImageFile(current), Ui.dp(this, 64)));
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)));
        LinearLayout texts = Ui.column(this);
        texts.addView(Ui.text(this, current.name, 19, Ui.INK, true));
        texts.addView(Ui.text(this, current.packageName, 13, Ui.MUTED, false));
        texts.addView(Ui.text(this, "v" + current.versionName
                + " (" + current.versionCode + ") • Android 8.0+", 13, Ui.MUTED, false));
        LinearLayout.LayoutParams textsParams = Ui.weight(1);
        textsParams.leftMargin = Ui.dp(this, 12);
        row.addView(texts, textsParams);
        summary.addView(row);
        page.addView(summary, Ui.withTop(summary, this, 12));

        LinearLayout table = Ui.card(this);
        String content = Project.SOURCE_URL.equals(current.sourceType)
                ? "Site • " + current.url
                : current.sourceDescription() + " • página inicial " + current.entry;
        addSummaryRow(table, "Conteúdo", content);
        String[] orientationNames = {"Paisagem", "Retrato", "Seguir o sistema"};
        String orientation = current.orientation >= 0 && current.orientation <= 2
                ? orientationNames[current.orientation] : "Automática";
        addSummaryRow(table, "Tela", orientation + " • tema " + current.themeColor);
        addSummaryRow(table, "Abertura", current.splash
                ? "Ativada • mín. " + String.format(Locale.US, "%.1f", current.splashMs / 1000.0) + "s"
                : "Desativada");
        addSummaryRow(table, "Menus", "none".equals(current.menuType) ? "Nenhum"
                : "bottom".equals(current.menuType) ? "Barra inferior" : "Menu lateral");
        addSummaryRow(table, "Permissões", Permissions.summary(current));
        addSummaryRow(table, "Anúncios", current.adEnabled ? "Banner próprio" : "Desativado");
        addSummaryRow(table, "Compras", current.purchaseEnabled
                ? "Botão externo" : "Desativado");
        addSummaryRow(table, "Notificações", current.reminderEnabled
                ? "Lembrete diário às " + current.reminderTime
                : current.notifyEnabled ? "Pelo HTML (Forja.notify)" : "Desativado");
        addSummaryRow(table, "Saída", "APK");
        addSummaryRow(table, "Assinatura", KeyManager.MODE_DEVICE.equals(current.keyMode)
                ? "Chave deste aparelho"
                : "Chave exportável (recomendada)");
        page.addView(table, Ui.withTop(table, this, 12));

        LinearLayout editCard = Ui.card(this);
        editCard.addView(Ui.text(this, "Editar o conteúdo", 17, Ui.INK, true));
        TextView editHint = Ui.text(this,
                "Ajuste o código no editor do aparelho e gere de novo. "
                        + "Seu projeto fica salvo a cada mudança.",
                14, Ui.MUTED, false);
        editCard.addView(editHint, Ui.withTop(editHint, this, 6));
        Button editButton = Ui.secondaryButton(this, "Abrir editor de código");
        editButton.setOnClickListener(v -> {
            collectWizard();
            store.save();
            showEditor();
        });
        editCard.addView(editButton, Ui.withTop(editButton, this, 12));
        page.addView(editCard, Ui.withTop(editCard, this, 12));

        List<String> errors = validate(current);
        if (!errors.isEmpty()) {
            LinearLayout errorCard = Ui.column(this);
            errorCard.setBackground(Ui.rounded(0xFFFFE3E3, 16, this));
            errorCard.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
            errorCard.addView(Ui.text(this, "Antes de gerar, ajuste:", 15, Ui.ERROR, true));
            for (String error : errors) {
                TextView line = Ui.text(this, "• " + error, 14, 0xFF7A1F1F, false);
                errorCard.addView(line, Ui.withTop(line, this, 6));
            }
            page.addView(errorCard, Ui.withTop(errorCard, this, 14));
        }

        Button build = Ui.primaryButton(this, generating ? "Gerando..." : "🔧 Gerar APK");
        build.setEnabled(!generating && errors.isEmpty());
        build.setAlpha(build.isEnabled() ? 1f : 0.45f);
        build.setOnClickListener(v -> generateApk());
        LinearLayout.LayoutParams buildParams = Ui.withTop(build, this, 18);
        buildParams.height = Ui.dp(this, 58);
        page.addView(build, buildParams);
        TextView buildHint = Ui.text(this,
                "Assinado com a sua chave, sem marca d'água. Leva poucos segundos.",
                13, Ui.MUTED, false);
        buildHint.setGravity(Gravity.CENTER);
        page.addView(buildHint, Ui.withTop(buildHint, this, 8));

        if (!buildLog.isEmpty()) {
            LinearLayout logCard = Ui.column(this);
            logCard.setBackground(Ui.rounded(0xFF17122B, 16, this));
            logCard.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
            for (String line : buildLog) {
                TextView logLine = Ui.text(this, "• " + line, 13, 0xFFB8F1E4, false);
                logLine.setTypeface(Typeface.MONOSPACE);
                logCard.addView(logLine);
            }
            page.addView(logCard, Ui.withTop(logCard, this, 16));
        }

        if (lastGenerated != null && lastGenerated.exists() && !generating) {
            LinearLayout result = Ui.column(this);
            result.setBackground(Ui.rounded(0xFFE2F7EC, 18, this));
            result.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
            result.addView(Ui.text(this, "✅ APK pronto!", 19, Ui.SUCCESS, true));
            TextView info = Ui.text(this,
                    lastGenerated.getName() + "\n" + Store.formatSize(lastGenerated.length())
                            + " • " + current.packageName + " • v" + current.versionName,
                    14, Ui.INK, false);
            result.addView(info, Ui.withTop(info, this, 6));
            Button install = Ui.primaryButton(this, "📲 Instalar no aparelho");
            install.setOnClickListener(v -> installApk(lastGenerated));
            result.addView(install, Ui.withTop(install, this, 14));
            LinearLayout rowButtons = Ui.row(this);
            Button share = Ui.secondaryButton(this, "Compartilhar");
            share.setOnClickListener(v -> shareApk(lastGenerated));
            Button save = Ui.secondaryButton(this, "Salvar em...");
            save.setOnClickListener(v -> saveApkAs(lastGenerated));
            rowButtons.addView(share, Ui.weight(1));
            LinearLayout.LayoutParams saveParams = Ui.weight(1);
            saveParams.leftMargin = Ui.dp(this, 10);
            rowButtons.addView(save, saveParams);
            result.addView(rowButtons, Ui.withTop(rowButtons, this, 10));
            Button nextVersion = Ui.ghostButton(this, current.autoVersionCode
                    ? "Código já aumentado para a próxima versão (" + current.versionCode + ")"
                    : "Preparar próxima versão (+1 no código)");
            nextVersion.setOnClickListener(v -> {
                if (current.autoVersionCode) {
                    toast("A próxima geração já usará o código " + current.versionCode);
                    return;
                }
                current.versionCode++;
                store.save();
                toast("Código da versão agora é " + current.versionCode
                        + ". Gere de novo quando quiser atualizar.");
                showWizard(13);
            });
            result.addView(nextVersion, Ui.withTop(nextVersion, this, 6));
            page.addView(result, Ui.withTop(result, this, 16));
        }
    }

    /** Configuração completa que vai dentro do APK gerado (assets/forja/config.json). */
    private JSONObject buildConfigJson(Project project) throws Exception {
        JSONObject config = new JSONObject();
        config.put("appName", project.name);
        config.put("author", project.author);
        config.put("entry", project.entry);
        if (Project.SOURCE_URL.equals(project.sourceType)) {
            config.put("startUrl", normalizedUrl(project.url));
        }
        // tela
        config.put("themeColor", project.themeColor);
        config.put("statusBarColor", project.statusBarColor);
        config.put("navBarColor", project.navBarColor);
        config.put("backgroundColor", project.backgroundColor);
        config.put("darkBackground", project.darkBackground);
        config.put("darkBgColor", project.darkBgColor);
        config.put("darkMode", project.darkMode);
        config.put("fullscreen", project.fullscreen);
        config.put("hideStatusBar", project.hideStatusBar);
        config.put("progressBar", project.progressBar);
        config.put("statusOpacity", project.statusOpacity);
        config.put("statusIcons", project.statusIcons);
        config.put("navOpacity", project.navOpacity);
        config.put("navIcons", project.navIcons);
        config.put("cutout", project.cutout);
        config.put("keepAwake", project.keepAwake);
        // abertura
        config.put("splash", project.splash);
        config.put("splashText", project.splashText.isEmpty()
                ? project.name : project.splashText);
        config.put("splashColor", project.splashColor);
        config.put("splashMs", project.splashMs);
        config.put("splashShowName", project.splashShowName);
        // menus
        config.put("menuType", project.menuType);
        config.put("menuItems", project.menuItems);
        // webview
        config.put("pullRefresh", project.pullRefresh);
        config.put("hideScrollbar", project.hideScrollbar);
        config.put("zoom", project.zoom);
        config.put("externalMode", project.externalMode);
        config.put("backTwice", project.backTwice);
        config.put("edgeSwipe", project.edgeSwipe);
        config.put("offlinePage", project.offlinePage);
        config.put("cacheMode", project.cacheMode);
        config.put("textZoom", project.textZoom);
        config.put("desktop", project.desktop);
        // permissões
        config.put("askFirstOpen", project.askFirstOpen);
        org.json.JSONArray runtimePermissions = new org.json.JSONArray();
        for (String permission : Permissions.runtimeNames(project)) {
            runtimePermissions.put(permission);
        }
        config.put("runtimePermissions", runtimePermissions);
        // anúncios, compras, notificações
        config.put("adEnabled", project.adEnabled);
        config.put("adText", project.adText);
        config.put("adUrl", project.adUrl);
        config.put("adPosition", project.adPosition);
        config.put("purchaseEnabled", project.purchaseEnabled);
        config.put("purchaseLabel", project.purchaseLabel);
        config.put("purchaseUrl", project.purchaseUrl);
        config.put("reminderEnabled", project.reminderEnabled);
        config.put("reminderTime", project.reminderTime);
        config.put("reminderTitle", project.reminderTitle.isEmpty()
                ? project.name : project.reminderTitle);
        config.put("reminderBody", project.reminderBody);
        // avançado
        config.put("userAgent", project.userAgent);
        config.put("customCss", project.customCss);
        config.put("customJs", project.customJs);
        config.put("blockedDomains", project.blockedDomains);
        config.put("injectBridge", project.injectBridge);
        return config;
    }

    private void generateApk() {
        collectWizard();
        List<String> errors = validate(current);
        if (!errors.isEmpty()) {
            toast(errors.get(0));
            showWizard(13);
            return;
        }
        generating = true;
        buildLog.clear();
        buildLog.add("Preparando a forja...");
        showWizard(13);
        final Project project = current;
        final int usedVersionCode = project.versionCode;
        new Thread(() -> {
            long start = System.currentTimeMillis();
            try {
                File template = ensureTemplate();
                JSONObject config = buildConfigJson(project);

                String fileName = Project.slug(project.name)
                        + "-v" + project.versionName + ".apk";
                File output = new File(store.outputDir(), fileName);

                ApkGenerator.Request request = new ApkGenerator.Request();
                request.templateApk = template;
                request.wwwDir = Project.SOURCE_URL.equals(project.sourceType)
                        ? null : store.wwwDir(project);
                request.appName = project.name;
                request.packageName = project.packageName;
                request.versionName = project.versionName;
                request.versionCode = usedVersionCode;
                request.orientation = project.orientation;
                request.configJson = config.toString();
                request.iconPngs = IconMaker.pngsByDensity(project, store.iconImageFile(project));
                request.permissions = Permissions.manifestNames(project);
                java.util.Map<String, Boolean> boolAttrs = new java.util.HashMap<>();
                boolAttrs.put("application.usesCleartextTraffic", project.cleartext);
                boolAttrs.put("application.allowBackup", project.allowBackup);
                boolAttrs.put("application.hardwareAccelerated", project.hardwareAccel);
                request.boolAttrs = boolAttrs;
                request.splashBgArgb = Ui.parseColor(project.splash
                        ? project.splashColor : project.backgroundColor, 0xFF17122B);
                if (project.hasSplashImage && store.splashImageFile(project).exists()) {
                    Bitmap bitmap = BitmapFactory.decodeFile(
                            store.splashImageFile(project).getAbsolutePath());
                    if (bitmap != null) {
                        Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 512, 512, true);
                        java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
                        scaled.compress(Bitmap.CompressFormat.PNG, 100, png);
                        request.splashPng = png.toByteArray();
                    }
                }
                request.signingKey = KeyManager.privateKey(this, project.keyMode);
                java.security.cert.Certificate cert =
                        KeyManager.certificate(this, project.keyMode);
                request.certificateDer = cert.getEncoded();
                request.publicKeyDer = cert.getPublicKey().getEncoded();
                request.outputApk = output;
                request.log = message -> runOnUiThread(() -> {
                    buildLog.add(message);
                    if ("wizard".equals(screen) && wizardStep == 13) showWizard(13);
                });
                long contentBytes = request.wwwDir == null
                        ? 0 : Importer.stats(request.wwwDir).bytes;
                long free = Importer.freeBytes(output.getParentFile());
                if (free < contentBytes + Importer.RESERVE_BYTES) {
                    throw new Exception("Sem espaço no celular para gerar o APK: "
                            + "o conteúdo tem " + Store.formatSize(contentBytes)
                            + " e só há " + Store.formatSize(free) + " livres. "
                            + "Libere espaço e tente de novo.");
                }
                ApkGenerator.generate(request);

                long elapsed = System.currentTimeMillis() - start;
                runOnUiThread(() -> {
                    generating = false;
                    lastGenerated = output;
                    project.lastApkName = output.getName();
                    project.lastBuiltAt = System.currentTimeMillis();
                    project.builtCount++;
                    if (project.autoVersionCode) {
                        project.versionCode = usedVersionCode + 1;
                    }
                    store.save();
                    buildLog.add("Tempo total: " + String.format(Locale.US, "%.1f", elapsed / 1000.0)
                            + " s • " + Store.formatSize(output.length()));
                    showWizard(13);
                    toast("APK pronto: " + output.getName());
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    generating = false;
                    buildLog.add("❌ Falhou: " + e.getMessage());
                    showWizard(13);
                    new AlertDialog.Builder(this)
                            .setTitle("Não consegui gerar o APK")
                            .setMessage(String.valueOf(e.getMessage()))
                            .setPositiveButton("Entendi", null)
                            .show();
                });
            }
        }).start();
    }

    private File ensureTemplate() throws Exception {
        File template = store.templateFile();
        int builderVersion = 1;
        try {
            builderVersion = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (Exception ignored) {
        }
        android.content.SharedPreferences prefs = getSharedPreferences("forja", MODE_PRIVATE);
        if (!template.exists() || prefs.getInt("templateVersion", 0) != builderVersion) {
            try (InputStream in = getAssets().open("template.apk");
                 OutputStream out = new FileOutputStream(template)) {
                byte[] buf = new byte[32 * 1024];
                int r;
                while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            }
            prefs.edit().putInt("templateVersion", builderVersion).apply();
        }
        return template;
    }

    private void installApk(File apk) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this)
                    .setTitle("Permitir instalação")
                    .setMessage("Para instalar o APK que você gerou, o Android pede uma "
                            + "permissão única para a Forja de APK. Toque em \"Abrir ajustes\", "
                            + "ative \"Permitir desta fonte\" e volte aqui.")
                    .setNegativeButton("Agora não", null)
                    .setPositiveButton("Abrir ajustes", (dialog, which) -> {
                        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName()));
                        startActivity(intent);
                    })
                    .show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(ApkFileProvider.uriFor(apk),
                "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (Exception e) {
            toast("Não consegui abrir o instalador: " + e.getMessage());
        }
    }

    private void shareApk(File apk) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("application/vnd.android.package-archive");
        intent.putExtra(Intent.EXTRA_STREAM, ApkFileProvider.uriFor(apk));
        intent.putExtra(Intent.EXTRA_SUBJECT, apk.getName());
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(intent, "Compartilhar APK"));
    }

    private void saveApkAs(File apk) {
        pendingSave = apk;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/vnd.android.package-archive");
        intent.putExtra(Intent.EXTRA_TITLE, apk.getName());
        startActivityForResult(intent, REQ_SAVE);
    }

    // ---------- seletores de arquivo ----------

    private void pickZip() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES,
                new String[]{"application/zip", "application/x-zip-compressed",
                        "application/octet-stream"});
        startActivityForResult(intent, REQ_ZIP);
    }

    private void pickHtmlFiles() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(intent, REQ_HTML);
    }

    private void pickFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        startActivityForResult(intent, REQ_FOLDER);
    }

    private void pickIconImage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        startActivityForResult(intent, REQ_ICON);
    }

    private void pickSplashImage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        startActivityForResult(intent, REQ_SPLASH_IMAGE);
    }

    private void importSplashImage(Uri uri) {
        new Thread(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                Bitmap bitmap = BitmapFactory.decodeStream(in);
                if (bitmap == null) throw new Exception("Não consegui ler essa imagem");
                int size = Math.min(bitmap.getWidth(), bitmap.getHeight());
                Bitmap square = Bitmap.createBitmap(bitmap,
                        (bitmap.getWidth() - size) / 2, (bitmap.getHeight() - size) / 2,
                        size, size);
                store.projectDir(current).mkdirs();
                try (OutputStream out = new FileOutputStream(store.splashImageFile(current))) {
                    square.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                runOnUiThread(() -> {
                    current.hasSplashImage = true;
                    store.save();
                    showWizard(4);
                    toast("Imagem da abertura definida");
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast("Erro na imagem: " + e.getMessage()));
            }
        }).start();
    }

    private void askKeyPassword(boolean exporting) {
        collectWizard();
        store.save();
        EditText password = new EditText(this);
        password.setHint("Senha do arquivo .p12");
        password.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        int pad = Ui.dp(this, 20);
        password.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 12));
        new AlertDialog.Builder(this)
                .setTitle(exporting ? "Salvar chave de assinatura" : "Importar chave")
                .setMessage(exporting
                        ? "Escolha uma senha para o arquivo .p12. Guarde o arquivo e a "
                                + "senha: com eles você continua atualizando seus apps "
                                + "em qualquer celular."
                        : "Informe a senha do arquivo .p12 que você vai escolher. "
                                + "A chave atual será substituída.")
                .setView(password)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton(exporting ? "Salvar" : "Escolher arquivo", (dialog, which) -> {
                    String value = password.getText().toString();
                    if (value.length() < 6) {
                        toast("Use uma senha com pelo menos 6 caracteres");
                        return;
                    }
                    if (exporting) {
                        new Thread(() -> {
                            try {
                                pendingExportBytes = KeyManager.exportP12(this, value);
                                runOnUiThread(() -> {
                                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                                    intent.setType("application/x-pkcs12");
                                    intent.putExtra(Intent.EXTRA_TITLE, "forja-chave.p12");
                                    startActivityForResult(intent, REQ_EXPORT_KEY);
                                });
                            } catch (Exception e) {
                                runOnUiThread(() ->
                                        toast("Erro ao exportar: " + e.getMessage()));
                            }
                        }).start();
                    } else {
                        pendingImportPassword = value;
                        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.setType("*/*");
                        startActivityForResult(intent, REQ_IMPORT_KEY);
                    }
                })
                .show();
    }

    private void importKeyFile(Uri uri) {
        String password = pendingImportPassword;
        pendingImportPassword = null;
        new Thread(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int r;
                while ((r = in.read(chunk)) > 0) buffer.write(chunk, 0, r);
                KeyManager.importP12(this, buffer.toByteArray(), password);
                runOnUiThread(() -> {
                    toast("Chave importada ✅");
                    if ("wizard".equals(screen)) showWizard(12);
                    else showSettings();
                });
            } catch (Exception e) {
                runOnUiThread(() -> new AlertDialog.Builder(this)
                        .setTitle("Não consegui importar")
                        .setMessage("Confira se o arquivo é um .p12 válido e se a senha "
                                + "está certa.\n\n" + e.getMessage())
                        .setPositiveButton("Entendi", null)
                        .show());
            }
        }).start();
    }

    private void exportCertificate() {
        collectWizard();
        store.save();
        new Thread(() -> {
            try {
                pendingExportBytes = KeyManager.certificatePem(this, current.keyMode)
                        .getBytes("UTF-8");
                runOnUiThread(() -> {
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("application/x-pem-file");
                    intent.putExtra(Intent.EXTRA_TITLE, "forja-certificado.pem");
                    startActivityForResult(intent, REQ_EXPORT_CERT);
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast("Erro: " + e.getMessage()));
            }
        }).start();
    }

    private void writePendingExport(Uri uri, String successMessage) {
        byte[] data = pendingExportBytes;
        pendingExportBytes = null;
        if (data == null) return;
        new Thread(() -> {
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                out.write(data);
                runOnUiThread(() -> toast(successMessage));
            } catch (Exception e) {
                runOnUiThread(() -> toast("Erro ao salvar: " + e.getMessage()));
            }
        }).start();
    }

    private void exportGradleProject() {
        collectWizard();
        store.save();
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        intent.putExtra(Intent.EXTRA_TITLE,
                Project.slug(current.name) + "-gradle.zip");
        startActivityForResult(intent, REQ_EXPORT_GRADLE);
    }

    private void writeGradleProject(Uri uri) {
        final Project project = current;
        AlertDialog dialog = progressDialog("Montando o projeto Gradle...");
        new Thread(() -> {
            try {
                String configJson = buildConfigJson(project).toString();
                java.util.Map<String, byte[]> icons = IconMaker.pngsByDensity(
                        project, store.iconImageFile(project));
                File wwwDir = Project.SOURCE_URL.equals(project.sourceType)
                        ? null : store.wwwDir(project);
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    GradleExporter.export(this, project, wwwDir, configJson, icons, out);
                }
                runOnUiThread(() -> {
                    dialog.dismiss();
                    toast("Projeto Gradle exportado ✅");
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    dialog.dismiss();
                    toast("Erro ao exportar: " + e.getMessage());
                });
            }
        }).start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        switch (requestCode) {
            case REQ_ZIP:
                if (data.getData() != null) importZip(data.getData());
                break;
            case REQ_HTML: {
                List<Uri> uris = new ArrayList<>();
                ClipData clip = data.getClipData();
                if (clip != null) {
                    for (int i = 0; i < clip.getItemCount(); i++) {
                        uris.add(clip.getItemAt(i).getUri());
                    }
                } else if (data.getData() != null) {
                    uris.add(data.getData());
                }
                if (!uris.isEmpty()) importHtmlFiles(uris);
                break;
            }
            case REQ_FOLDER:
                if (data.getData() != null) importFolder(data.getData());
                break;
            case REQ_ICON:
                if (data.getData() != null) importIcon(data.getData());
                break;
            case REQ_SAVE:
                if (data.getData() != null && pendingSave != null) saveCopy(data.getData());
                break;
            case REQ_SPLASH_IMAGE:
                if (data.getData() != null) importSplashImage(data.getData());
                break;
            case REQ_EXPORT_KEY:
                if (data.getData() != null) {
                    writePendingExport(data.getData(), "Chave salva ✅ Guarde a senha!");
                }
                break;
            case REQ_EXPORT_CERT:
                if (data.getData() != null) {
                    writePendingExport(data.getData(), "Certificado salvo ✅");
                }
                break;
            case REQ_IMPORT_KEY:
                if (data.getData() != null) importKeyFile(data.getData());
                break;
            case REQ_EXPORT_GRADLE:
                if (data.getData() != null) writeGradleProject(data.getData());
                break;
        }
    }

    private AlertDialog progressDialog(String message) {
        LinearLayout layout = Ui.row(this);
        layout.setPadding(Ui.dp(this, 24), Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 20));
        layout.addView(new ProgressBar(this));
        TextView text = Ui.text(this, message, 16, Ui.INK, false);
        LinearLayout.LayoutParams params = Ui.weight(1);
        params.leftMargin = Ui.dp(this, 16);
        layout.addView(text, params);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(layout)
                .setCancelable(false).create();
        dialog.show();
        return dialog;
    }

    private void finishImport(Importer.Stats stats, String label, AlertDialog dialog) {
        runOnUiThread(() -> {
            dialog.dismiss();
            current.sourceLabel = label;
            if (stats.entry != null) current.entry = stats.entry;
            store.save();
            toast("Importado: " + stats.files + " arquivo(s), "
                    + Store.formatSize(stats.bytes));
            showWizard(2);
        });
    }

    private void failImport(Exception e, AlertDialog dialog) {
        runOnUiThread(() -> {
            dialog.dismiss();
            new AlertDialog.Builder(this)
                    .setTitle("Não consegui importar")
                    .setMessage(String.valueOf(e.getMessage()))
                    .setPositiveButton("Entendi", null)
                    .show();
            showWizard(2);
        });
    }

    private void importZip(Uri uri) {
        AlertDialog dialog = progressDialog("Abrindo o ZIP...");
        String label = Importer.displayName(getContentResolver(), uri);
        new Thread(() -> {
            try {
                Importer.Stats stats = Importer.extractZip(
                        getContentResolver(), uri, store.wwwDir(current));
                finishImport(stats, label, dialog);
            } catch (Exception e) {
                failImport(e, dialog);
            }
        }).start();
    }

    private void importHtmlFiles(List<Uri> uris) {
        AlertDialog dialog = progressDialog("Copiando arquivos...");
        String label = uris.size() == 1
                ? Importer.displayName(getContentResolver(), uris.get(0))
                : uris.size() + " arquivos";
        new Thread(() -> {
            try {
                Importer.Stats stats = Importer.copyFiles(
                        getContentResolver(), uris, store.wwwDir(current));
                finishImport(stats, label, dialog);
            } catch (Exception e) {
                failImport(e, dialog);
            }
        }).start();
    }

    private void importFolder(Uri uri) {
        AlertDialog dialog = progressDialog("Copiando a pasta...");
        String label = Importer.displayName(getContentResolver(), uri);
        new Thread(() -> {
            try {
                Importer.Stats stats = Importer.copyFolder(
                        getContentResolver(), uri, store.wwwDir(current));
                finishImport(stats, label, dialog);
            } catch (Exception e) {
                failImport(e, dialog);
            }
        }).start();
    }

    private void importIcon(Uri uri) {
        new Thread(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                Bitmap bitmap = BitmapFactory.decodeStream(in);
                if (bitmap == null) throw new Exception("Imagem inválida");
                int max = 512;
                if (bitmap.getWidth() > max || bitmap.getHeight() > max) {
                    float scale = Math.min((float) max / bitmap.getWidth(),
                            (float) max / bitmap.getHeight());
                    bitmap = Bitmap.createScaledBitmap(bitmap,
                            Math.round(bitmap.getWidth() * scale),
                            Math.round(bitmap.getHeight() * scale), true);
                }
                File target = store.iconImageFile(current);
                File parent = target.getParentFile();
                if (parent != null) parent.mkdirs();
                try (OutputStream out = new FileOutputStream(target)) {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                runOnUiThread(() -> {
                    collectWizard();
                    current.hasIconImage = true;
                    store.save();
                    toast("Ícone atualizado");
                    showWizard(1);
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast("Não consegui usar a imagem: " + e.getMessage()));
            }
        }).start();
    }

    private void saveCopy(Uri target) {
        File source = pendingSave;
        pendingSave = null;
        new Thread(() -> {
            try (InputStream in = new java.io.FileInputStream(source);
                 OutputStream out = getContentResolver().openOutputStream(target)) {
                byte[] buf = new byte[64 * 1024];
                int r;
                while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
                runOnUiThread(() -> toast("APK salvo: " + source.getName()));
            } catch (Exception e) {
                runOnUiThread(() -> toast("Não consegui salvar: " + e.getMessage()));
            }
        }).start();
    }

    // ---------- editor de código ----------

    private File codeFile() {
        return new File(store.wwwDir(current), current.entry == null
                || current.entry.isEmpty() ? "index.html" : current.entry);
    }

    private void showEditor() {
        screen = "editor";
        undoStack.clear();
        redoStack.clear();

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(0xFF17122B);

        LinearLayout toolbar = Ui.row(this);
        toolbar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 4));
        Button back = Ui.button(this, "←", Color.TRANSPARENT, Color.WHITE);
        back.setOnClickListener(v -> {
            saveCode(false);
            showWizard(2);
        });
        toolbar.addView(back);
        LinearLayout titles = Ui.column(this);
        titles.addView(Ui.text(this, codeFile().getName(), 16, Color.WHITE, true));
        TextView counts = Ui.text(this, "", 12, 0xFFB8B2D9, false);
        titles.addView(counts);
        toolbar.addView(titles, Ui.weight(1));
        Button undo = Ui.button(this, "↩", Color.TRANSPARENT, Color.WHITE);
        Button redo = Ui.button(this, "↪", Color.TRANSPARENT, Color.WHITE);
        Button search = Ui.button(this, "🔍", Color.TRANSPARENT, Color.WHITE);
        Button previewToggle = Ui.button(this, "👁️ Prévia", Ui.TEAL, Color.WHITE);
        toolbar.addView(undo);
        toolbar.addView(redo);
        toolbar.addView(search);
        toolbar.addView(previewToggle);
        root.addView(toolbar);

        FrameLayout frame = new FrameLayout(this);
        codeEditor = new EditText(this);
        codeEditor.setTypeface(Typeface.MONOSPACE);
        codeEditor.setTextSize(14);
        codeEditor.setTextColor(0xFFEDE9FF);
        codeEditor.setHintTextColor(0xFF8B84B8);
        codeEditor.setBackgroundColor(0xFF17122B);
        codeEditor.setGravity(Gravity.TOP | Gravity.START);
        codeEditor.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        codeEditor.setSingleLine(false);
        codeEditor.setHorizontallyScrolling(false);
        String code;
        try {
            code = codeFile().exists() ? Store.readText(codeFile())
                    : Templates.starterHtml(current.name);
        } catch (Exception e) {
            code = Templates.starterHtml(current.name);
        }
        suppressUndo = true;
        codeEditor.setText(code);
        suppressUndo = false;
        frame.addView(codeEditor, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        editorPreview = new WebView(this);
        editorPreview.setVisibility(View.GONE);
        setupPreviewWebView(editorPreview);
        frame.addView(editorPreview, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(frame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        Runnable updateCounts = () -> {
            String text = codeEditor.getText().toString();
            int lines = text.isEmpty() ? 0 : text.split("\n", -1).length;
            counts.setText(lines + " linhas • " + text.length() + " caracteres");
        };
        updateCounts.run();
        codeEditor.addTextChangedListener(new TextWatcher() {
            private String before = "";
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {
                before = s.toString();
            }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                updateCounts.run();
                long now = System.currentTimeMillis();
                if (!suppressUndo && now - lastUndoPush > 900) {
                    undoStack.add(before);
                    if (undoStack.size() > 60) undoStack.remove(0);
                    redoStack.clear();
                    lastUndoPush = now;
                }
            }
        });

        undo.setOnClickListener(v -> {
            if (undoStack.isEmpty()) return;
            redoStack.add(codeEditor.getText().toString());
            suppressUndo = true;
            codeEditor.setText(undoStack.remove(undoStack.size() - 1));
            codeEditor.setSelection(codeEditor.getText().length());
            suppressUndo = false;
            updateCounts.run();
        });
        redo.setOnClickListener(v -> {
            if (redoStack.isEmpty()) return;
            undoStack.add(codeEditor.getText().toString());
            suppressUndo = true;
            codeEditor.setText(redoStack.remove(redoStack.size() - 1));
            codeEditor.setSelection(codeEditor.getText().length());
            suppressUndo = false;
            updateCounts.run();
        });
        search.setOnClickListener(v -> {
            EditText query = Ui.input(this, "Buscar no código", "");
            new AlertDialog.Builder(this)
                    .setTitle("Buscar")
                    .setView(query)
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Buscar", (dialog, which) -> {
                        String text = codeEditor.getText().toString();
                        String term = query.getText().toString();
                        int from = Math.max(0, codeEditor.getSelectionEnd());
                        int index = text.indexOf(term, from);
                        if (index < 0) index = text.indexOf(term);
                        if (index < 0) {
                            toast("Não achei \"" + term + "\"");
                        } else {
                            codeEditor.requestFocus();
                            codeEditor.setSelection(index, index + term.length());
                        }
                    })
                    .show();
        });
        previewToggle.setOnClickListener(v -> {
            if (editorPreview.getVisibility() == View.VISIBLE) {
                editorPreview.setVisibility(View.GONE);
                codeEditor.setVisibility(View.VISIBLE);
                previewToggle.setText("👁️ Prévia");
            } else {
                saveCode(false);
                editorPreview.loadUrl(localPreviewUrl(current.entry));
                editorPreview.setVisibility(View.VISIBLE);
                codeEditor.setVisibility(View.GONE);
                previewToggle.setText("</> Código");
            }
        });

        LinearLayout snippets = Ui.row(this);
        snippets.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 2));
        String[][] snippetData = {
                {"Título", "<h1>Título</h1>\n"},
                {"Botão", "<button onclick=\"alert('Oi!')\">Toque aqui</button>\n"},
                {"Texto", "<p>Escreva aqui.</p>\n"},
                {"Imagem", "<img src=\"\" alt=\"\" style=\"max-width:100%\">\n"},
                {"Script", "<script>\n// seu JavaScript\n</script>\n"},
        };
        for (String[] snippet : snippetData) {
            Button chip = Ui.button(this, snippet[0], 0xFF2C2850, Color.WHITE);
            chip.setTextSize(13);
            chip.setMinHeight(Ui.dp(this, 40));
            chip.setOnClickListener(v -> insertSnippet(snippet[1]));
            LinearLayout.LayoutParams params = Ui.wrapWrap();
            params.rightMargin = Ui.dp(this, 6);
            snippets.addView(chip, params);
        }
        ScrollView snippetScroll = new ScrollView(this);
        android.widget.HorizontalScrollView horizontal =
                new android.widget.HorizontalScrollView(this);
        horizontal.setHorizontalScrollBarEnabled(false);
        horizontal.addView(snippets);
        root.addView(horizontal);

        Button save = Ui.primaryButton(this, "Salvar código");
        save.setOnClickListener(v -> {
            saveCode(true);
            showWizard(2);
        });
        LinearLayout.LayoutParams saveParams = Ui.matchWrap();
        saveParams.setMargins(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 14));
        root.addView(save, saveParams);

        setContentView(root);
    }

    private void insertSnippet(String snippet) {
        int start = Math.max(0, codeEditor.getSelectionStart());
        int end = Math.max(start, codeEditor.getSelectionEnd());
        undoStack.add(codeEditor.getText().toString());
        codeEditor.getText().replace(start, end, snippet);
        codeEditor.setSelection(start + snippet.length());
        codeEditor.requestFocus();
    }

    private void saveCode(boolean notify) {
        if (current == null || codeEditor == null) return;
        try {
            Store.writeText(codeFile(), codeEditor.getText().toString());
            if (Project.SOURCE_URL.equals(current.sourceType)) {
                current.sourceType = Project.SOURCE_CODE;
            }
            store.save();
            if (notify) toast("Código salvo");
        } catch (Exception e) {
            toast("Não consegui salvar: " + e.getMessage());
        }
    }

    // ---------- prévia ----------

    private void setupPreviewWebView(WebView webView) {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setAllowUniversalAccessFromFileURLs(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        final File wwwDir = current == null ? null : store.wwwDir(current);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view,
                                                              WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (!"forja.local".equals(uri.getHost()) || wwwDir == null) return null;
                String path = Uri.decode(uri.getPath() == null ? "" : uri.getPath());
                if (path.startsWith("/")) path = path.substring(1);
                if (path.isEmpty() || path.endsWith("/")) path += "index.html";
                File file = new File(wwwDir, path);
                try {
                    String canonical = file.getCanonicalPath();
                    if (!canonical.startsWith(wwwDir.getCanonicalPath())) return null;
                    if (!file.isFile()) {
                        if (!path.contains(".")) {
                            file = new File(wwwDir, current.entry);
                        } else {
                            return new WebResourceResponse("text/plain", "UTF-8", 404,
                                    "Not Found", new java.util.HashMap<>(),
                                    new java.io.ByteArrayInputStream(
                                            ("Não encontrado: " + path).getBytes("UTF-8")));
                        }
                    }
                    java.util.Map<String, String> headers = new java.util.HashMap<>();
                    headers.put("Access-Control-Allow-Origin", "*");
                    return new WebResourceResponse(previewMime(file.getName()), "UTF-8",
                            200, "OK", headers, new FileInputStream(file));
                } catch (Exception e) {
                    return null;
                }
            }
        });
    }

    private String previewMime(String name) {
        String lower = name.toLowerCase(Locale.US);
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html";
        if (lower.endsWith(".css")) return "text/css";
        if (lower.endsWith(".js") || lower.endsWith(".mjs")) return "text/javascript";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".woff2")) return "font/woff2";
        if (lower.endsWith(".woff")) return "font/woff";
        if (lower.endsWith(".ttf")) return "font/ttf";
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".webm")) return "video/webm";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".wav")) return "audio/wav";
        if (lower.endsWith(".ogg")) return "audio/ogg";
        if (lower.endsWith(".wasm")) return "application/wasm";
        if (lower.endsWith(".glb")) return "model/gltf-binary";
        return "application/octet-stream";
    }

    private String localPreviewUrl(String entryPath) {
        StringBuilder path = new StringBuilder();
        for (String segment : entryPath.split("/")) {
            if (path.length() > 0) path.append('/');
            path.append(Uri.encode(segment));
        }
        return "https://forja.local/" + path;
    }

    private void showPreview() {
        screen = "preview";
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);
        LinearLayout toolbar = Ui.row(this);
        toolbar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        Button back = Ui.ghostButton(this, "← Voltar");
        back.setOnClickListener(v -> showWizard(2));
        toolbar.addView(back);
        TextView title = Ui.text(this, "Prévia • " + current.name, 16, Ui.INK, true);
        toolbar.addView(title, Ui.weight(1));
        root.addView(toolbar);

        WebView webView = new WebView(this);
        setupPreviewWebView(webView);
        Button reload = Ui.secondaryButton(this, "↻ Recarregar");
        reload.setOnClickListener(v -> webView.reload());
        toolbar.addView(reload);
        root.addView(webView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        if (Project.SOURCE_URL.equals(current.sourceType)) {
            String url = normalizedUrl(current.url);
            if (url == null) {
                toast("Endereço inválido");
                showWizard(2);
                return;
            }
            webView.loadUrl(url);
        } else {
            File entry = new File(store.wwwDir(current), current.entry);
            if (!entry.exists()) {
                toast("Página inicial não encontrada: " + current.entry);
                showWizard(2);
                return;
            }
            webView.loadUrl(localPreviewUrl(current.entry));
        }
        setContentView(root);
    }

    // ---------- utilidades ----------

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    @Override
    public void onBackPressed() {
        switch (screen) {
            case "editor":
                saveCode(false);
                showWizard(2);
                break;
            case "preview":
                showWizard(2);
                break;
            case "wizard":
                if (wizardStep > 1) {
                    collectWizard();
                    store.save();
                    showWizard(wizardStep - 1);
                } else {
                    collectWizard();
                    store.save();
                    showProjects();
                }
                break;
            case "projects":
            case "templates":
            case "settings":
                showHome();
                break;
            default:
                super.onBackPressed();
        }
    }
}
