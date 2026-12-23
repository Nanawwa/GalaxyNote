package io.github.nanawwa.galaxynote;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.PopupMenu;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;

import java.io.IOException;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity implements Board.Events {
    private static final int BG = 0xff171717;
    private static final int PANEL = 0xff242424;
    private static final int PANEL_RAISED = 0xff2d2d2d;
    private static final int PAPER_AREA = 0xff202020;
    private static final int TEXT = 0xfff1f1f1;
    private static final int MUTED = 0xff999999;
    private static final int ACCENT = 0xff6373ff;
    private static final int ACCENT_DIM = 0xff30335d;
    private static final int PICK_IMPORT = 40;
    private static final int PICK_IMAGE = 41;
    private static final int PICK_EXPORT = 42;
    private static final int PICK_PDF = 43;
    private static final int RECORD_AUDIO = 44;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Library library;
    private Media media;
    private Notebook current;
    private Board board;
    private int currentPage;
    private boolean libraryMode = true;
    private boolean searchFavoriteOnly;
    private boolean searchTrash;
    private String selectedFolder = "";
    private String selectedTag = "";
    private String search = "";
    private LinearLayout root;
    private LinearLayout body;
    private LinearLayout toolRow;
    private TextView title;
    private TextView status;
    private int ink = 0xff202630;
    private float stroke = 4;
    private String selectedTool = "fountain";
    private String shape = "rect";
    private boolean penOnly;
    private LinearLayout pageStripRow;
    private HorizontalScrollView pageStripScroll;
    private MediaRecorder recorder;
    private File recordingFile;
    private AlertDialog recordingDialog;
    private AlertDialog audioListDialog;
    private TextView recordingTime;
    private long recordingStartedAt;
    private MediaPlayer player;
    private final Runnable recordingTicker = new Runnable() {
        @Override
        public void run() {
            if (recordingTime == null || recorder == null) return;
            recordingTime.setText(formatDuration(System.currentTimeMillis() - recordingStartedAt));
            main.postDelayed(this, 500);
        }
    };
    private final OnBackInvokedCallback backCallback = this::handleBack;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false);
        window.setStatusBarColor(0xfff7f9fa);
        window.setNavigationBarColor(0xfff7f9fa);
        int systemUi = 0;
        if (android.os.Build.VERSION.SDK_INT >= 23) systemUi |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (android.os.Build.VERSION.SDK_INT >= 26) systemUi |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        window.getDecorView().setSystemUiVisibility(systemUi);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
        }
        library = new Library(this);
        media = new Media(getContentResolver(), library);
        try {
            library.load();
        } catch (Exception error) {
            Toast.makeText(this, "笔记库损坏，已启动空白库", Toast.LENGTH_LONG).show();
        }
        if (library.notes.isEmpty()) seed();
        showLibrary();
    }

    private void seed() {
        Notebook note = new Notebook("我的第一本笔记");
        note.pages.add(new Notebook.Page());
        library.notes.add(note);
        save();
    }

    @Override
    protected void onDestroy() {
        finishRecording(false);
        releasePlayer();
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
        }
        save();
        io.shutdown();
        super.onDestroy();
    }

    private void save() {
        try {
            library.save(library.snapshot());
        } catch (Exception error) {
            Toast.makeText(this, "保存失败", Toast.LENGTH_SHORT).show();
        }
    }

    private void saveAsync() {
        byte[] data;
        try {
            data = library.snapshot();
        } catch (Exception error) {
            Toast.makeText(this, "保存失败", Toast.LENGTH_SHORT).show();
            return;
        }
        io.execute(() -> {
            try {
                library.save(data);
            } catch (IOException error) {
                main.post(() -> Toast.makeText(this, "保存失败", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void base(boolean editor) {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((view, windowInsets) -> {
                Insets insets = windowInsets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(insets.left, insets.top, insets.right, insets.bottom);
                return windowInsets;
            });
        }
        setContentView(root);
        root.requestApplyInsets();
        root.addView(topBar(editor), new LinearLayout.LayoutParams(-1, dp(58)));
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private View topBar(boolean editor) {
        LinearLayout bar = row();
        bar.setPadding(dp(8), dp(4), dp(8), dp(4));
        bar.setBackgroundColor(PANEL);
        if (editor && displayWidthDp() < 900) {
            addToolbarIcon(bar, "‹", "返回笔记库", v -> showLibrary());
            addToolbarIcon(bar, "▤", "页面目录", v -> pageSidebar());
            title = addText(bar, current.title, 17, v -> renameNote(), 0);
            title.setTextColor(TEXT);
            title.setTypeface(null, Typeface.BOLD);
            addToolbarIcon(bar, "✎", "书写模式", v -> {
                selectedTool = "fountain";
                board.setTool("fountain");
                refreshTools();
            });
            addToolbarIcon(bar, "⋯", "更多", this::editorMenu);
        } else if (editor) {
            addToolbarIcon(bar, "‹", "返回笔记库", v -> showLibrary());
            addToolbarIcon(bar, "☁", "同步和备份", v -> Toast.makeText(this, "云同步将在本机版中使用导出文件完成", Toast.LENGTH_SHORT).show());
            addToolbarIcon(bar, "▣", "拍照插入", v -> pickImage());
            addToolbarIcon(bar, "⌗", "页面目录", v -> pageSidebar());
            addToolbarIcon(bar, "●", "录音", v -> startRecording());
            title = addText(bar, current.title, 17, v -> renameNote(), 0);
            title.setTextColor(TEXT);
            title.setTypeface(null, Typeface.BOLD);
            title.setGravity(Gravity.CENTER_VERTICAL);
            addToolbarIcon(bar, "✎", "书写模式", v -> { selectedTool = "fountain"; board.setTool("fountain"); refreshTools(); });
            addToolbarIcon(bar, "▱", "阅读模式", v -> { selectedTool = "read"; board.setTool("read"); refreshTools(); });
            addToolbarIcon(bar, "A", "文字工具", v -> promptText());
            addToolbarIcon(bar, "▱", "图层", v -> layersDialog());
            addToolbarIcon(bar, "＋", "添加页面", v -> addPage());
            addToolbarIcon(bar, "▤", "页面缩略图", v -> pageSidebar());
            addToolbarIcon(bar, "☷", "工具设置", v -> editorMenu(v));
            addToolbarIcon(bar, "⋯", "更多", this::editorMenu);
        } else {
            addToolbarIcon(bar, "☰", "打开笔记库导航", v -> librarySidebar());
            TextView brand = addText(bar, "GalaxyNote", 20, null, 0);
            brand.setTextColor(TEXT);
            brand.setTypeface(null, Typeface.BOLD);
            addToolbarIcon(bar, "⌕", "搜索笔记", v -> searchDialog());
            addToolbarIcon(bar, "＋", "新建笔记", v -> createNote());
            addToolbarIcon(bar, "⇩", "导入文件", v -> libraryMenu(v));
            addToolbarIcon(bar, "⋯", "更多", this::libraryMenu);
        }
        return bar;
    }

    private void showLibrary() {
        libraryMode = true;
        base(false);
        LinearLayout tabs = row();
        tabs.setPadding(dp(10), 0, dp(10), 0);
        tabs.setBackgroundColor(PANEL);
        addTab(tabs, "全部", !searchFavoriteOnly && !searchTrash, () -> {
            searchFavoriteOnly = false; searchTrash = false; selectedFolder = ""; selectedTag = ""; showLibrary();
        });
        addTab(tabs, "收藏", searchFavoriteOnly, () -> {
            searchFavoriteOnly = true; searchTrash = false; selectedFolder = ""; selectedTag = ""; showLibrary();
        });
        addTab(tabs, "回收站", searchTrash, () -> {
            searchTrash = true; searchFavoriteOnly = false; selectedFolder = ""; selectedTag = ""; showLibrary();
        });
        body.addView(tabs, new LinearLayout.LayoutParams(-1, dp(44)));
        renderLibrary();
    }

    private void renderLibrary() {
        if (body.getChildCount() > 1) body.removeViews(1, body.getChildCount() - 1);
        LinearLayout workspace = row();
        workspace.setBackgroundColor(BG);
        workspace.addView(libraryNavigation(), new LinearLayout.LayoutParams(dp(188), -1));

        LinearLayout content = column();
        content.setPadding(dp(14), dp(12), dp(14), dp(18));
        TextView heading = addText(content, searchTrash ? "回收站" : searchFavoriteOnly ? "收藏" : "全部笔记", 24, null, -1);
        heading.setTextColor(TEXT);
        heading.setTypeface(null, Typeface.BOLD);

        android.widget.GridLayout grid = new android.widget.GridLayout(this);
        float density = getResources().getDisplayMetrics().density;
        int availableColumns = (int) (getResources().getDisplayMetrics().widthPixels / density) - 188 - 32;
        grid.setColumnCount(Math.max(1, Math.min(8, availableColumns / 166)));
        grid.setUseDefaultMargins(false);
        for (Notebook note : filteredNotes()) grid.addView(noteCard(note));
        if (grid.getChildCount() == 0) {
            TextView empty = addText(content, searchTrash ? "回收站是空的" : "没有匹配的笔记", 16, null, -1);
            empty.setTextColor(MUTED);
            empty.setPadding(dp(20), dp(50), dp(20), dp(20));
        }
        ScrollViewCompat scroll = new ScrollViewCompat(this);
        scroll.setFillViewport(true);
        scroll.addView(grid);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        workspace.addView(content, new LinearLayout.LayoutParams(0, -1, 1));
        body.addView(workspace, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private View libraryNavigation() {
        LinearLayout nav = column();
        nav.setPadding(dp(12), dp(16), dp(12), dp(16));
        nav.setBackgroundColor(PANEL);
        TextView searchButton = addNavItem(nav, "⌕  搜索", false, v -> searchDialog());
        searchButton.setTextSize(17);
        addNavItem(nav, "▤  全部笔记", !searchFavoriteOnly && !searchTrash && selectedFolder.isEmpty(), v -> {
            searchFavoriteOnly = false; searchTrash = false; selectedFolder = ""; selectedTag = ""; showLibrary();
        });
        addNavItem(nav, "★  收藏", searchFavoriteOnly, v -> {
            searchFavoriteOnly = true; searchTrash = false; selectedFolder = ""; selectedTag = ""; showLibrary();
        });
        addNavItem(nav, "⌁  未分类", false, v -> {
            searchFavoriteOnly = false; searchTrash = false; selectedFolder = "__uncategorized__"; selectedTag = ""; renderLibrary();
        });
        addNavItem(nav, "▱  回收站", searchTrash, v -> {
            searchFavoriteOnly = false; searchTrash = true; selectedFolder = ""; selectedTag = ""; showLibrary();
        });
        addNavItem(nav, "＋  文件夹", false, v -> folderDialog());
        for (String folder : library.folders) {
            addNavItem(nav, "   " + folder, folder.equals(selectedFolder), v -> {
                searchFavoriteOnly = false; searchTrash = false; selectedFolder = folder; selectedTag = ""; renderLibrary();
            });
        }
        ArrayList<String> tags = new ArrayList<>();
        for (Notebook note : library.notes) {
            for (String tag : note.tags.split(",")) {
                String value = tag.trim();
                if (!value.isEmpty() && !tags.contains(value)) tags.add(value);
            }
        }
        addNavItem(nav, "#  标签", selectedTag.isEmpty(), v -> {
            selectedTag = "";
            renderLibrary();
        });
        for (String tag : tags) {
            addNavItem(nav, "   # " + tag, selectedTag.equals(tag), v -> {
                searchFavoriteOnly = false;
                searchTrash = false;
                selectedFolder = "";
                selectedTag = tag;
                renderLibrary();
            });
        }
        Space spacer = new Space(this);
        nav.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1));
        addNavItem(nav, "⚙  设置", false, v -> settingsDialog());
        return nav;
    }

    private TextView addNavItem(LinearLayout parent, String label, boolean active, View.OnClickListener action) {
        TextView item = addText(parent, label, 15, action, -1);
        item.setTextColor(active ? TEXT : 0xffd0d0d0);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(14), 0, dp(8), 0);
        if (active) item.setBackgroundColor(ACCENT_DIM);
        return item;
    }

    private ArrayList<Notebook> filteredNotes() {
        ArrayList<Notebook> result = new ArrayList<>();
        for (Notebook note : library.notes) {
            if (note.trashed != searchTrash) continue;
            if (!searchFavoriteOnly && searchTrash && note.trashed) {
                // Trash shows every deleted note.
            } else if (searchFavoriteOnly && !note.favorite) continue;
            if ("__uncategorized__".equals(selectedFolder) && !note.folder.isEmpty()) continue;
            if (!selectedFolder.isEmpty() && !"__uncategorized__".equals(selectedFolder)
                    && !selectedFolder.equals(note.folder)) continue;
            if (!selectedTag.isEmpty() && !hasTag(note, selectedTag)) continue;
            if (!search.isEmpty() && !note.title.toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT))) continue;
            result.add(note);
        }
        result.sort(Comparator.comparingLong((Notebook n) -> n.modified).reversed());
        return result;
    }

    private boolean hasTag(Notebook note, String selected) {
        for (String tag : note.tags.split(",")) {
            if (tag.trim().equalsIgnoreCase(selected)) return true;
        }
        return false;
    }

    private View noteCard(Notebook note) {
        LinearLayout card = column();
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(8), dp(8), dp(8), dp(10));
        GradientDrawable background = new GradientDrawable();
        background.setColor(PANEL);
        background.setCornerRadius(dp(7));
        card.setBackground(background);
        card.setOnClickListener(v -> openNote(note));
        PageThumbnail preview = new PageThumbnail(note.pages.get(0), -1, false);
        preview.setBackgroundColor(Color.WHITE);
        card.addView(preview, new LinearLayout.LayoutParams(dp(136), dp(166)));
        TextView name = addText(card, note.title, 14, null, -1);
        name.setTextColor(TEXT);
        name.setTypeface(null, Typeface.BOLD);
        name.setMaxLines(2);
        name.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView meta = addText(card, note.pages.size() + " 页 · " + ago(note.modified), 12, null, -1);
        meta.setTextColor(MUTED);
        meta.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout actions = row();
        TextView star = addText(actions, note.favorite ? "★" : "☆", 19, v -> {
            note.favorite = !note.favorite;
            note.modified = System.currentTimeMillis();
            saveAsync(); renderLibrary();
        }, 42);
        star.setGravity(Gravity.CENTER);
        star.setTextColor(note.favorite ? 0xffffc857 : MUTED);
        TextView more = addText(actions, "⋯", 21, v -> noteMenu(note, v), 42);
        more.setGravity(Gravity.CENTER);
        actions.setGravity(Gravity.CENTER);
        card.addView(actions, new LinearLayout.LayoutParams(-1, dp(30)));
        android.widget.GridLayout.LayoutParams params = new android.widget.GridLayout.LayoutParams();
        params.width = dp(154);
        params.height = dp(240);
        params.setMargins(dp(6), dp(6), dp(6), dp(10));
        card.setLayoutParams(params);
        return card;
    }

    private void openNote(Notebook note) {
        current = note;
        current.trashed = false;
        currentPage = Math.max(0, Math.min(current.openedPage, current.pages.size() - 1));
        libraryMode = false;
        showEditor();
    }

    private void showEditor() {
        base(true);
        board = new Board(this, this, (asset, page) -> {
            try { return media.bitmap(asset, page); } catch (IOException error) { return null; }
        });
        board.setBackgroundColor(PAPER_AREA);
        body.addView(editorTabs(), new LinearLayout.LayoutParams(-1, dp(38)));
        loadPage();
        body.addView(board, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(pageStrip(), new LinearLayout.LayoutParams(-1, dp(58)));
        root.addView(editorTools(), new LinearLayout.LayoutParams(-1, dp(54)));
        root.addView(editorFooter(), new LinearLayout.LayoutParams(-1, dp(48)));
    }

    private View editorTabs() {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = row();
        tabs.setBackgroundColor(0xff1d1d1d);
        for (Notebook note : library.notes) {
            if (note.trashed) continue;
            TextView tab = addText(tabs, note.title, 13, v -> openNote(note), 128);
            tab.setTextColor(note == current ? TEXT : MUTED);
            tab.setGravity(Gravity.CENTER);
            if (note == current) tab.setBackgroundColor(PANEL_RAISED);
        }
        scroll.addView(tabs);
        return scroll;
    }

    private View editorTools() {
        toolRow = row();
        toolRow.setPadding(dp(6), dp(4), dp(6), dp(4));
        toolRow.setBackgroundColor(PANEL);
        toolRow.setGravity(Gravity.CENTER_VERTICAL);
        Button undo = button("↶", v -> {
            board.undo();
            saveAsync();
        }, 44);
        Button redo = button("↷", v -> {
            board.redo();
            saveAsync();
        }, 44);
        toolRow.addView(undo);
        toolRow.addView(redo);
        String[] tools = {"fountain", "pen", "marker", "pencil", "brush", "erase", "partial", "select", "shape", "text", "image", "tape", "read", "hand"};
        for (String tool : tools) {
            String label = switch (tool) {
                case "fountain" -> "✒";
                case "pen" -> "✍";
                case "marker" -> "▰";
                case "pencil" -> "✎";
                case "brush" -> "♢";
                case "erase" -> "▱";
                case "partial" -> "◌";
                case "select" -> "⌁";
                case "shape" -> "◇";
                case "text" -> "T";
                case "image" -> "▧";
                case "tape" -> "▤";
                case "read" -> "▥";
                default -> "✋";
            };
            addTool(toolRow, label, tool);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(toolRow);
        return scroll;
    }

    private void addTool(LinearLayout row, String label, String tool) {
        TextView button = addText(row, label, 13, v -> {
            selectedTool = tool;
            if (tool.equals("text")) {
                promptText();
                return;
            }
            if (tool.equals("image")) {
                pickImage();
                return;
            }
            if (tool.equals("shape")) {
                shapeMenu(v);
                return;
            }
            if (tool.equals("select")) {
                lassoMenu(v);
                return;
            }
            board.setTool(tool);
            board.ink = ink;
            board.width = stroke;
            board.shape = shape;
            status.setText(toolLabel(tool));
            refreshTools();
        }, 54);
        button.setTag(tool);
        button.setGravity(Gravity.CENTER);
        button.setTextSize(22);
        button.setTextColor(tool.equals(selectedTool) ? TEXT : 0xffc6c6c6);
        button.setBackgroundColor(tool.equals(selectedTool) ? ACCENT_DIM : Color.TRANSPARENT);
    }

    private String toolLabel(String tool) {
        return switch (tool) {
            case "fountain" -> "钢笔";
            case "pen" -> "圆珠笔";
            case "marker" -> "荧光笔";
            case "pencil" -> "铅笔";
            case "brush" -> "毛笔";
            case "erase" -> "橡皮擦";
            case "partial" -> "局部擦除";
            case "select" -> "套索";
            case "shape" -> "图形";
            case "text" -> "文字";
            case "image" -> "图片";
            case "tape" -> "胶带";
            case "read" -> "阅读模式";
            default -> "平移画布";
        };
    }

    private void refreshTools() {
        if (toolRow == null) return;
        for (int i = 0; i < toolRow.getChildCount(); i++) {
            View child = toolRow.getChildAt(i);
            child.setBackgroundColor(child.getTag() != null && child.getTag().equals(selectedTool)
                    ? 0xffd9f0f8 : Color.TRANSPARENT);
        }
    }

    private View pageStrip() {
        pageStripScroll = new HorizontalScrollView(this);
        pageStripScroll.setHorizontalScrollBarEnabled(false);
        rebuildPageStrip();
        return pageStripScroll;
    }

    private void rebuildPageStrip() {
        if (pageStripScroll == null) return;
        pageStripRow = row();
        pageStripRow.setPadding(dp(8), dp(4), dp(8), dp(4));
        pageStripRow.setBackgroundColor(0xff1d1d1d);
        pageStripRow.addView(button("＋", v -> addPage(), 46));
        for (int i = 0; i < current.pages.size(); i++) {
            int page = i;
            PageThumbnail thumbnail = new PageThumbnail(current.pages.get(i), i, i == currentPage);
            thumbnail.setOnClickListener(v -> {
                currentPage = page;
                loadPage();
                rebuildPageStrip();
            });
            pageStripRow.addView(thumbnail, new LinearLayout.LayoutParams(dp(54), dp(50)));
        }
        pageStripScroll.removeAllViews();
        pageStripScroll.addView(pageStripRow);
    }

    private View editorFooter() {
        LinearLayout footer = row();
        footer.setPadding(dp(8), dp(2), dp(8), dp(2));
        footer.setBackgroundColor(PANEL);
        status = addText(footer, "钢笔", 13, v -> {
            if (board != null && board.hasSelection()) selectionMenu(v);
            else inkMenu();
        }, 0);
        status.setGravity(Gravity.CENTER_VERTICAL);
        status.setTextColor(MUTED);
        Button more = button("工具", v -> editorMenu(v), 58);
        footer.addView(more);
        return footer;
    }

    private void loadPage() {
        current.openedPage = currentPage;
        board.setPage(current.pages.get(currentPage));
        board.ink = ink;
        board.width = stroke;
        board.shape = shape;
        board.penOnly = penOnly;
        title.setText(current.title);
        current.modified = System.currentTimeMillis();
        saveAsync();
    }

    private Button button(String label, View.OnClickListener action, int width) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setOnClickListener(action);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setPadding(dp(6), 0, dp(6), 0);
        button.setTextColor(TEXT);
        button.setBackgroundColor(Color.TRANSPARENT);
        if (width > 0) button.setLayoutParams(new LinearLayout.LayoutParams(dp(width), -1));
        return button;
    }

    private TextView addToolbarIcon(LinearLayout parent, String glyph, String description,
                                    View.OnClickListener listener) {
        TextView view = addText(parent, glyph, 23, listener, 42);
        view.setTextColor(TEXT);
        view.setGravity(Gravity.CENTER);
        view.setContentDescription(description);
        return view;
    }

    private TextView addText(LinearLayout parent, String text, float size, View.OnClickListener listener, int width) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(0xff25313a);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(dp(8), 0, dp(8), 0);
        if (listener != null) view.setOnClickListener(listener);
        if (width > 0) parent.addView(view, new LinearLayout.LayoutParams(dp(width), -1));
        else if (width < 0) parent.addView(view, new LinearLayout.LayoutParams(-1, -2));
        else parent.addView(view, new LinearLayout.LayoutParams(0, -1, 1));
        return view;
    }

    private LinearLayout row() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.HORIZONTAL);
        return view;
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private void addTab(LinearLayout tabs, String label, boolean active, Runnable action) {
        TextView tab = addText(tabs, label, 14, v -> action.run(), 0);
        tab.setGravity(Gravity.CENTER);
        tab.setTextColor(active ? ACCENT : MUTED);
        tab.setBackgroundColor(active ? ACCENT_DIM : Color.TRANSPARENT);
        if (active) tab.setTypeface(null, Typeface.BOLD);
    }

    private void noteMenu(Notebook note, View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(note.favorite ? "取消收藏" : "收藏").setOnMenuItemClickListener(item -> {
            note.favorite = !note.favorite; saveAsync(); renderLibrary(); return true;
        });
        menu.getMenu().add(note.trashed ? "恢复笔记" : "移到回收站").setOnMenuItemClickListener(item -> {
            note.trashed = !note.trashed; note.modified = System.currentTimeMillis(); saveAsync(); renderLibrary(); return true;
        });
        menu.getMenu().add("重命名").setOnMenuItemClickListener(item -> { current = note; renameNote(); return true; });
        menu.getMenu().add("标签和文件夹").setOnMenuItemClickListener(item -> { metadataDialog(note); return true; });
        menu.show();
    }

    private void librarySidebar() {
        ArrayList<String> items = new ArrayList<>();
        items.add("全部笔记");
        items.add("收藏");
        items.add("回收站");
        for (String folder : library.folders) items.add("文件夹 · " + folder);
        items.add("新建文件夹");
        items.add("设置");
        new AlertDialog.Builder(this).setTitle("笔记库")
                .setItems(items.toArray(new String[0]), (dialog, which) -> {
                    if (which == 0) {
                        searchFavoriteOnly = false;
                        searchTrash = false;
                        selectedFolder = "";
                    } else if (which == 1) {
                        searchFavoriteOnly = true;
                        searchTrash = false;
                        selectedFolder = "";
                    } else if (which == 2) {
                        searchFavoriteOnly = false;
                        searchTrash = true;
                        selectedFolder = "";
                    } else if (which < library.folders.size() + 3) {
                        searchFavoriteOnly = false;
                        searchTrash = false;
                        selectedFolder = library.folders.get(which - 3);
                    } else if (which == library.folders.size() + 3) {
                        folderDialog();
                        return;
                    } else {
                        settingsDialog();
                        return;
                    }
                    renderLibrary();
                }).show();
    }

    private void libraryMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add("从 PDF / 图片 / GalaxyNote 导入").setOnMenuItemClickListener(item -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "image/*", "application/zip", "application/octet-stream"});
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(intent, PICK_IMPORT);
            return true;
        });
        menu.getMenu().add("新建文件夹").setOnMenuItemClickListener(item -> {
            folderDialog();
            return true;
        });
        menu.getMenu().add("设置").setOnMenuItemClickListener(item -> {
            settingsDialog();
            return true;
        });
        menu.show();
    }

    private void editorMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add("导出当前页 PNG").setOnMenuItemClickListener(item -> {
            export("png", false, currentPage);
            return true;
        });
        menu.getMenu().add("导出整个笔记 PDF").setOnMenuItemClickListener(item -> {
            export("pdf", false, currentPage);
            return true;
        });
        menu.getMenu().add("导出 GalaxyNote 文件").setOnMenuItemClickListener(item -> {
            export("archive", true, currentPage);
            return true;
        });
        menu.getMenu().add("新页面").setOnMenuItemClickListener(item -> { addPage(); return true; });
        menu.getMenu().add("页面和纸张").setOnMenuItemClickListener(item -> {
            pageSettings();
            return true;
        });
        menu.getMenu().add("图层").setOnMenuItemClickListener(item -> {
            layersDialog();
            return true;
        });
        menu.getMenu().add("页面目录").setOnMenuItemClickListener(item -> {
            pageSidebar();
            return true;
        });
        menu.getMenu().add("录音").setOnMenuItemClickListener(item -> {
            startRecording();
            return true;
        });
        menu.getMenu().add("录音列表").setOnMenuItemClickListener(item -> {
            recordingsDialog();
            return true;
        });
        menu.getMenu().add("关于").setOnMenuItemClickListener(item -> {
            aboutDialog();
            return true;
        });
        menu.show();
    }

    private void export(String format, boolean tape, int page) {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(format.equals("pdf") ? "application/pdf" : format.equals("archive") ? "application/zip" : "image/png");
        intent.putExtra(Intent.EXTRA_TITLE, current.title + (format.equals("pdf") ? ".pdf" : format.equals("archive") ? ".galaxynote" : ".png"));
        startActivityForResult(intent, PICK_EXPORT);
        exportFormat = format;
        exportTape = tape;
        exportPage = page;
    }

    private String exportFormat;
    private boolean exportTape;
    private int exportPage;

    private void startRecording() {
        if (recorder != null) {
            Toast.makeText(this, "录音正在进行", Toast.LENGTH_SHORT).show();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, RECORD_AUDIO);
            return;
        }
        try {
            recordingFile = library.asset(Notebook.id() + ".m4a");
            MediaRecorder active = new MediaRecorder();
            active.setAudioSource(MediaRecorder.AudioSource.MIC);
            active.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            active.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            active.setAudioEncodingBitRate(128000);
            active.setAudioSamplingRate(44100);
            active.setOutputFile(recordingFile.getPath());
            active.prepare();
            active.start();
            recorder = active;
            recordingStartedAt = System.currentTimeMillis();
            showRecordingDialog();
            main.post(recordingTicker);
        } catch (Exception error) {
            if (recorder != null) recorder.reset();
            if (recorder != null) recorder.release();
            recorder = null;
            deleteRecordingFile();
            Toast.makeText(this, "无法开始录音", Toast.LENGTH_LONG).show();
        }
    }

    private void showRecordingDialog() {
        LinearLayout form = column();
        form.setPadding(dp(24), dp(8), dp(24), 0);
        recordingTime = addText(form, "00:00", 28, null, -1);
        recordingTime.setGravity(Gravity.CENTER);
        TextView hint = addText(form, "录音会关联到当前页面", 14, null, -1);
        hint.setGravity(Gravity.CENTER);
        recordingDialog = new AlertDialog.Builder(this).setTitle("正在录音")
                .setView(form)
                .setNegativeButton("取消录音", (dialog, which) -> finishRecording(false))
                .setPositiveButton("停止并保存", (dialog, which) -> finishRecording(true))
                .create();
        recordingDialog.setCanceledOnTouchOutside(false);
        recordingDialog.setOnDismissListener(dialog -> {
            if (recorder != null) finishRecording(false);
        });
        recordingDialog.show();
    }

    private void finishRecording(boolean keep) {
        main.removeCallbacks(recordingTicker);
        MediaRecorder active = recorder;
        recorder = null;
        boolean saved = keep;
        if (active != null) {
            try {
                if (keep) active.stop();
                else saved = false;
            } catch (RuntimeException error) {
                saved = false;
            } finally {
                active.reset();
                active.release();
            }
        }
        if (recordingDialog != null && recordingDialog.isShowing()) {
            recordingDialog.setOnDismissListener(null);
            recordingDialog.dismiss();
        }
        recordingDialog = null;
        recordingTime = null;
        if (saved && recordingFile != null && recordingFile.exists() && current != null) {
            String name = "录音 " + (current.recordings.size() + 1);
            current.recordings.add(new Notebook.Recording(recordingFile.getName(), name, currentPage));
            current.modified = System.currentTimeMillis();
            saveAsync();
            Toast.makeText(this, "录音已保存", Toast.LENGTH_SHORT).show();
        } else {
            deleteRecordingFile();
        }
        recordingFile = null;
    }

    private void deleteRecordingFile() {
        if (recordingFile == null) return;
        if (recordingFile.exists() && !recordingFile.delete()) {
            recordingFile.deleteOnExit();
        }
    }

    private String formatDuration(long elapsed) {
        long seconds = Math.max(0, elapsed / 1000);
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }

    private void releasePlayer() {
        if (player == null) return;
        player.release();
        player = null;
    }

    private void recordingsDialog() {
        if (audioListDialog != null && audioListDialog.isShowing()) audioListDialog.dismiss();
        if (current.recordings.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("录音列表").setMessage("当前笔记没有录音")
                    .setPositiveButton("好", null).show();
            return;
        }
        LinearLayout list = column();
        for (int i = 0; i < current.recordings.size(); i++) {
            int index = i;
            Notebook.Recording recording = current.recordings.get(i);
            LinearLayout row = row();
            TextView name = addText(row, recording.title() + " · 第" + (recording.page() + 1) + "页",
                    15, v -> playRecording(recording), 0);
            name.setPadding(dp(12), 0, dp(4), 0);
            row.addView(button("导出", v -> exportRecording(index), 62));
            row.addView(button("删除", v -> {
                deleteRecording(index);
                recordingsDialog();
            }, 62));
            list.addView(row, new LinearLayout.LayoutParams(-1, dp(52)));
        }
        audioListDialog = new AlertDialog.Builder(this).setTitle("录音列表")
                .setView(list)
                .setNegativeButton("关闭", null).create();
        audioListDialog.setOnDismissListener(dialog -> audioListDialog = null);
        audioListDialog.show();
    }

    private void exportRecording(int index) {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("audio/mp4");
        intent.putExtra(Intent.EXTRA_TITLE, current.recordings.get(index).title() + ".m4a");
        exportFormat = "audio";
        exportPage = index;
        exportTape = false;
        startActivityForResult(intent, PICK_EXPORT);
    }

    private void deleteRecording(int index) {
        Notebook.Recording recording = current.recordings.remove(index);
        try {
            File file = library.asset(recording.asset());
            if (file.exists() && !file.delete()) file.deleteOnExit();
        } catch (IOException ignored) {
            // The notebook stays valid even if an already missing asset cannot be removed.
        }
        saveAsync();
    }

    private void playRecording(Notebook.Recording recording) {
        try {
            releasePlayer();
            File file = library.asset(recording.asset());
            player = new MediaPlayer();
            player.setDataSource(file.getPath());
            player.setOnCompletionListener(done -> releasePlayer());
            player.prepare();
            player.start();
            Toast.makeText(this, "正在播放 · " + recording.title(), Toast.LENGTH_SHORT).show();
        } catch (Exception error) {
            releasePlayer();
            Toast.makeText(this, "录音无法播放", Toast.LENGTH_SHORT).show();
        }
    }

    private void selectionMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add("复制选区").setOnMenuItemClickListener(item -> {
            board.editSelection(true);
            saveAsync();
            return true;
        });
        menu.getMenu().add("删除选区").setOnMenuItemClickListener(item -> {
            board.editSelection(false);
            saveAsync();
            return true;
        });
        menu.getMenu().add("取消选择").setOnMenuItemClickListener(item -> {
            board.clearSelection();
            return true;
        });
        menu.show();
    }

    private void lassoMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add("自由套索").setOnMenuItemClickListener(item -> {
            selectedTool = "select";
            board.setTool("select");
            status.setText("自由套索");
            refreshTools();
            return true;
        });
        menu.getMenu().add("矩形套索").setOnMenuItemClickListener(item -> {
            selectedTool = "select";
            board.setTool("selectRect");
            status.setText("矩形套索");
            refreshTools();
            return true;
        });
        menu.show();
    }

    private void pageSidebar() {
        String[] items = new String[current.pages.size()];
        for (int i = 0; i < current.pages.size(); i++) {
            Notebook.Page page = current.pages.get(i);
            String name = page.title.isEmpty() ? "未命名页面" : page.title;
            items[i] = (page.bookmarked ? "★ " : "") + "第" + (i + 1) + "页 · " + name;
        }
        new AlertDialog.Builder(this).setTitle("页面目录")
                .setItems(items, (dialog, which) -> {
                    currentPage = which;
                    showEditor();
                }).setNegativeButton("关闭", null).show();
    }

    private void promptText() {
        EditText input = new EditText(this);
        input.setHint("输入文字");
        new AlertDialog.Builder(this).setTitle("插入文字").setView(input)
                .setNegativeButton("取消", null).setPositiveButton("插入", (d, w) -> {
                    board.insert("text", input.getText().toString(), ink, Math.max(14, stroke * 5), 1);
                    saveAsync();
                }).show();
    }

    private void pickImage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, PICK_IMAGE);
    }

    private void renameNote() {
        EditText input = new EditText(this);
        input.setText(current.title);
        new AlertDialog.Builder(this).setTitle("重命名笔记").setView(input)
                .setNegativeButton("取消", null).setPositiveButton("保存", (d, w) -> {
                    String text = input.getText().toString().trim();
                    if (!text.isEmpty()) {
                        current.title = text;
                        if (title != null) title.setText(text);
                        saveAsync();
                        if (libraryMode) renderLibrary();
                    }
                }).show();
    }

    private void createNote() {
        new AlertDialog.Builder(this).setTitle("新建笔记")
                .setItems(new String[]{"新建笔记", "无界笔记", "导入文件", "快捷笔记"}, (dialog, which) -> {
                    if (which == 2) {
                        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        intent.setType("*/*");
                        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                                "application/pdf", "application/vnd.ms-powerpoint", "application/msword",
                                "application/epub+zip", "image/*", "application/zip"});
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        startActivityForResult(intent, PICK_IMPORT);
                    } else {
                        createNamedNote(which == 1);
                    }
                }).setNegativeButton("取消", null).show();
    }

    private void createNamedNote(boolean infinite) {
        EditText input = new EditText(this);
        input.setHint(infinite ? "无界笔记名称" : "笔记名称");
        new AlertDialog.Builder(this).setTitle(infinite ? "新建无界笔记" : "新建笔记").setView(input)
                .setNegativeButton("取消", null).setPositiveButton("创建", (d, w) -> {
                    String name = input.getText().toString().trim();
                    Notebook note = new Notebook(name.isEmpty() ? "未命名笔记" : name);
                    note.cover = Notebook.COVERS[library.notes.size() % Notebook.COVERS.length];
                    Notebook.Page page = new Notebook.Page();
                    page.infinite = infinite;
                    if (infinite) page.paper = "blank";
                    note.pages.add(page);
                    library.notes.add(note);
                    saveAsync();
                    openNote(note);
                }).show();
    }

    private void addPage() {
        if (current == null) return;
        Notebook.Page page = new Notebook.Page();
        page.paper = current.pages.get(currentPage).paper;
        page.color = current.pages.get(currentPage).color;
        current.pages.add(page);
        currentPage = current.pages.size() - 1;
        saveAsync();
        showEditor();
    }

    private void searchDialog() {
        EditText input = new EditText(this);
        input.setText(search);
        input.setHint("搜索笔记名称");
        new AlertDialog.Builder(this).setTitle("搜索").setView(input)
                .setNegativeButton("取消", null).setPositiveButton("搜索", (d, w) -> {
                    search = input.getText().toString().trim(); renderLibrary();
                }).show();
    }

    private void metadataDialog(Notebook note) {
        LinearLayout form = column();
        EditText folder = new EditText(this);
        folder.setHint("文件夹");
        folder.setText(note.folder);
        form.addView(folder);
        EditText tags = new EditText(this);
        tags.setHint("标签，用逗号分隔");
        tags.setText(note.tags);
        form.addView(tags);
        new AlertDialog.Builder(this).setTitle("标签和文件夹").setView(form)
                .setNegativeButton("取消", null).setPositiveButton("保存", (d, w) -> {
                    note.folder = folder.getText().toString().trim();
                    note.tags = tags.getText().toString().trim();
                    saveAsync(); if (libraryMode) renderLibrary();
                }).show();
    }

    private void folderDialog() {
        EditText input = new EditText(this);
        input.setHint("文件夹名称");
        new AlertDialog.Builder(this).setTitle("新建文件夹").setView(input)
                .setNegativeButton("取消", null).setPositiveButton("保存", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty() && !library.folders.contains(name)) {
                        library.folders.add(name);
                        saveAsync();
                        if (libraryMode) renderLibrary();
                    }
                }).show();
    }

    private void settingsDialog() {
        LinearLayout form = column();
        CheckBox only = new CheckBox(this);
        only.setText("只允许手写笔在页面上绘制");
        only.setChecked(penOnly);
        form.addView(only);
        new AlertDialog.Builder(this).setTitle("设置").setView(form)
                .setNegativeButton("取消", null).setPositiveButton("保存", (d, w) -> {
                    penOnly = only.isChecked(); if (board != null) board.penOnly = penOnly;
                }).show();
    }

    private void inkMenu() {
        LinearLayout form = column();
        SeekBar size = new SeekBar(this);
        size.setMax(120);
        size.setProgress(Math.round(stroke * 8));
        form.addView(size);
        String[] colors = {"黑色", "蓝色", "红色", "绿色", "紫色"};
        Spinner color = new Spinner(this);
        color.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, colors));
        form.addView(color);
        new AlertDialog.Builder(this).setTitle("笔刷设置").setView(form)
                .setNegativeButton("取消", null).setPositiveButton("应用", (d, w) -> {
                    stroke = Math.max(.5f, size.getProgress() / 8f);
                    int[] values = {0xff202630, 0xff187ca6, 0xffd64545, 0xff2e8b57, 0xff7655a5};
                    ink = values[Math.max(0, Math.min(values.length - 1, color.getSelectedItemPosition()))];
                    if (board != null) { board.width = stroke; board.ink = ink; }
                }).show();
    }

    private void shapeMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        String[][] options = {{"矩形", "rect"}, {"圆形", "oval"}, {"直线", "line"}, {"箭头", "arrow"}, {"三角形", "triangle"}, {"表格", "table"}};
        for (String[] option : options) menu.getMenu().add(option[0]).setOnMenuItemClickListener(item -> {
            shape = option[1]; selectedTool = "shape"; board.setTool("shape"); board.shape = shape; return true;
        });
        menu.show();
    }

    private void pageSettings() {
        Notebook.Page page = current.pages.get(currentPage);
        LinearLayout form = column();
        EditText pageTitle = new EditText(this);
        pageTitle.setHint("页面标题，用于目录");
        pageTitle.setText(page.title);
        form.addView(pageTitle);
        Spinner paper = new Spinner(this);
        paper.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"空白", "点阵", "横线", "方格", "康奈尔", "五线谱", "等距", "日计划"}));
        paper.setSelection(Math.max(0, List.of(Drawing.PAPERS).indexOf(page.paper)));
        form.addView(paper);
        CheckBox infinite = new CheckBox(this);
        infinite.setText("无限画布");
        infinite.setChecked(page.infinite);
        form.addView(infinite);
        CheckBox bookmarked = new CheckBox(this);
        bookmarked.setText("加入页面目录书签");
        bookmarked.setChecked(page.bookmarked);
        form.addView(bookmarked);
        new AlertDialog.Builder(this).setTitle("页面设置").setView(form)
                .setNegativeButton("取消", null).setPositiveButton("应用", (d, w) -> {
                    page.title = pageTitle.getText().toString().trim();
                    page.paper = Drawing.PAPERS[paper.getSelectedItemPosition()];
                    page.infinite = infinite.isChecked();
                    page.bookmarked = bookmarked.isChecked();
                    board.setPage(page);
                    rebuildPageStrip();
                    saveAsync();
                }).show();
    }

    private void layersDialog() {
        LinearLayout list = column();
        for (int i = current.pages.get(currentPage).layers.size() - 1; i >= 0; i--) {
            Notebook.Layer layer = current.pages.get(currentPage).layers.get(i);
            LinearLayout layerRow = row();
            Button select = button(layer.name, v -> {
                board.selectLayer(layer);
                status.setText("图层 · " + layer.name);
            }, 92);
            layerRow.addView(select);
            CheckBox visible = new CheckBox(this);
            visible.setText("显示");
            visible.setChecked(layer.visible);
            visible.setOnCheckedChangeListener((button, checked) -> {
                layer.visible = checked;
                board.invalidate();
                saveAsync();
            });
            layerRow.addView(visible, new LinearLayout.LayoutParams(0, -1, 1));
            CheckBox locked = new CheckBox(this);
            locked.setText("锁定");
            locked.setChecked(layer.locked);
            locked.setOnCheckedChangeListener((button, checked) -> {
                layer.locked = checked;
                saveAsync();
            });
            layerRow.addView(locked, new LinearLayout.LayoutParams(0, -1, 1));
            list.addView(layerRow);
        }
        new AlertDialog.Builder(this).setTitle("图层").setView(list)
                .setNegativeButton("关闭", null).setPositiveButton("新增图层", (d, w) -> {
                    current.pages.get(currentPage).layers.add(new Notebook.Layer(String.valueOf(current.pages.get(currentPage).layers.size() + 1)));
                    board.setPage(current.pages.get(currentPage)); saveAsync();
                }).show();
    }

    private void aboutDialog() {
        new AlertDialog.Builder(this).setTitle("GalaxyNote")
                .setMessage("开源平板白板与手写笔记\n版本 0.1.0\n\n数据保存在本机应用空间。通过 GalaxyNote 文件可迁移笔记。")
                .setPositiveButton("好", null).show();
    }

    private String ago(long time) {
        long minutes = Math.max(0, (System.currentTimeMillis() - time) / 60000);
        return minutes < 1 ? "刚刚" : minutes < 60 ? minutes + " 分钟前" : minutes < 1440 ? minutes / 60 + " 小时前" : minutes / 1440 + " 天前";
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int displayWidthDp() {
        return Math.round(getResources().getDisplayMetrics().widthPixels
                / getResources().getDisplayMetrics().density);
    }

    private final class PageThumbnail extends View {
        private final Drawing thumbnailDrawing = new Drawing();
        private final Notebook.Page page;
        private final int number;
        private final boolean selected;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        PageThumbnail(Notebook.Page page, int number, boolean selected) {
            super(MainActivity.this);
            this.page = page;
            this.number = number;
            this.selected = selected;
            setContentDescription("第" + (number + 1) + "页缩略图");
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float footer = dp(14);
            float scale = Math.min((getWidth() - dp(6)) / (float) page.width,
                    (getHeight() - footer - dp(4)) / (float) page.height);
            scale = Math.max(.01f, scale);
            float left = (getWidth() - page.width * scale) * .5f;
            float top = dp(2);
            int saved = canvas.save();
            canvas.translate(left, top);
            canvas.scale(scale, scale);
            thumbnailDrawing.page(canvas, page, new RectF(0, 0, page.width, page.height),
                    (asset, pageIndex) -> media.cached(asset, pageIndex), true);
            canvas.restoreToCount(saved);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(selected ? 2 : 1));
            paint.setColor(selected ? 0xff0b7cad : 0xffc5cdd2);
            canvas.drawRoundRect(new RectF(dp(1), dp(1), getWidth() - dp(1),
                    getHeight() - footer), dp(3), dp(3), paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextSize(dp(11));
            paint.setColor(selected ? 0xff0b7cad : 0xff45515a);
            paint.setTextAlign(Paint.Align.CENTER);
            if (number >= 0) {
                canvas.drawText((page.bookmarked ? "★ " : "") + (number + 1),
                        getWidth() * .5f, getHeight() - dp(3), paint);
            }
        }
    }

    private static final class ScrollViewCompat extends android.widget.ScrollView {
        ScrollViewCompat(Activity context) { super(context); }
    }

    @Override
    public void changed() {
        current.modified = System.currentTimeMillis();
        saveAsync();
        if (status != null) status.setText(selectedTool.equals("erase") ? "橡皮" : "已保存");
    }

    @Override
    public void selectionChanged() {
        if (status != null && board != null && board.hasSelection()) status.setText("已选择");
    }

    @Override
    public void openLink(String target) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(target))); }
        catch (ActivityNotFoundException error) { Toast.makeText(this, "没有可打开此链接的应用", Toast.LENGTH_SHORT).show(); }
    }

    @Override
    public void layerUnavailable() {
        Toast.makeText(this, "当前图层不可编辑", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != RECORD_AUDIO) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            startRecording();
        } else {
            Toast.makeText(this, "需要麦克风权限才能录音", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == PICK_IMPORT) {
            io.execute(() -> {
                try {
                    Notebook note = media.importDocument(uri);
                    main.post(() -> { library.notes.add(note); saveAsync(); openNote(note); });
                } catch (Exception error) { main.post(() -> Toast.makeText(this, "导入失败：" + error.getMessage(), Toast.LENGTH_LONG).show()); }
            });
        } else if (request == PICK_IMAGE) {
            io.execute(() -> {
                try {
                    String asset = media.copy(uri, "image");
                    main.post(() -> {
                        board.insert("image", asset, 0xffffffff, 1, 1);
                        Notebook.Mark last = current.pages.get(currentPage).layers.get(0).marks.get(
                                current.pages.get(currentPage).layers.get(0).marks.size() - 1);
                        last.points.clear();
                        float ratio = 1;
                        try {
                            Bitmap image = media.bitmap(asset, -1);
                            ratio = image.getWidth() / (float) image.getHeight();
                        } catch (IOException ignored) {}
                        float size = Math.min(current.pages.get(currentPage).width * .66f, 460);
                        float x = (current.pages.get(currentPage).width - size) * .5f;
                        float y = (current.pages.get(currentPage).height - size / ratio) * .5f;
                        last.points.add(new Notebook.Sample(x, y, 1));
                        last.points.add(new Notebook.Sample(x + size, y + size / ratio, 1));
                        saveAsync(); board.invalidate();
                    });
                } catch (IOException error) { main.post(() -> Toast.makeText(this, "图片导入失败", Toast.LENGTH_LONG).show()); }
            });
        } else if (request == PICK_EXPORT) {
            io.execute(() -> {
                try {
                    media.export(uri, current, exportPage, exportFormat, exportTape);
                    main.post(() -> Toast.makeText(this, "导出完成", Toast.LENGTH_SHORT).show());
                } catch (Exception error) { main.post(() -> Toast.makeText(this, "导出失败：" + error.getMessage(), Toast.LENGTH_LONG).show()); }
            });
        }
    }

    private void handleBack() {
        if (!libraryMode) showLibrary(); else finish();
    }

    @SuppressLint("GestureBackNavigation")
    @Override
    public void onBackPressed() {
        handleBack();
    }

}
