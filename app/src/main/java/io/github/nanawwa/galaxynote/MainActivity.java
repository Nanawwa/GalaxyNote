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
import android.view.inputmethod.InputMethodManager;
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
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.Toast;

import org.json.JSONException;

import java.io.IOException;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity implements Board.Events {
    private static final int BG = 0xfff5f5f5;
    private static final int PANEL = Color.WHITE;
    private static final int PANEL_RAISED = 0xfff1f2f4;
    private static final int PAPER_AREA = 0xffe9edf1;
    private static final int TEXT = 0xff26272b;
    private static final int MUTED = 0xff777982;
    private static final int ACCENT = 0xff625aff;
    private static final int ACCENT_DIM = 0xffeeedff;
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
    private Board secondaryBoard;
    private Board activeBoard;
    private LinearLayout editorWorkspace;
    private LinearLayout editorPanelItems;
    private View editorPanelView;
    private TextView primaryCanvasTitle;
    private TextView secondaryCanvasTitle;
    private String editorPanelFilter = "all";
    private LinearLayout libraryItems;
    private boolean splitEditor;
    private int secondaryPage;
    private String editorPanel = "";
    private String panelSearch = "";
    private int currentPage;
    private String selectedLayerName = "";
    private boolean libraryMode = true;
    private boolean searchFavoriteOnly;
    private boolean searchTrash;
    private String selectedFolder = "";
    private String selectedTag = "";
    private String search = "";
    private String librarySort = "modified";
    private boolean libraryGridMode = true;
    private boolean librarySelectMode;
    private final Set<String> selectedNoteIds = new HashSet<>();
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
    private float eraserWidth = 18;
    private LinearLayout pageStripRow;
    private ScrollView pageStripScroll;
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
        window.setStatusBarColor(Color.WHITE);
        window.setNavigationBarColor(Color.WHITE);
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
        if (state != null) {
            searchFavoriteOnly = state.getBoolean("library.favorite");
            searchTrash = state.getBoolean("library.trash");
            selectedFolder = state.getString("library.folder", "");
            selectedTag = state.getString("library.tag", "");
            search = state.getString("library.search", "");
            libraryGridMode = state.getBoolean("library.grid", true);
            librarySort = state.getString("library.sort", "modified");
            librarySelectMode = state.getBoolean("library.select", false);
            ArrayList<String> savedSelection = state.getStringArrayList("library.selectedNotes");
            if (savedSelection != null) selectedNoteIds.addAll(savedSelection);
            selectedTool = state.getString("editor.tool", "fountain");
            shape = state.getString("editor.shape", "rect");
            ink = state.getInt("editor.ink", ink);
            stroke = state.getFloat("editor.stroke", stroke);
            eraserWidth = state.getFloat("editor.eraserWidth", eraserWidth);
            penOnly = state.getBoolean("editor.penOnly", false);
            String noteId = state.getString("editor.note");
            for (Notebook note : library.notes) {
                if (note.id.equals(noteId) && !note.trashed) {
                    current = note;
                    currentPage = Math.max(0, Math.min(state.getInt("editor.page"), note.pages.size() - 1));
                    splitEditor = state.getBoolean("editor.split");
                    secondaryPage = Math.max(0, Math.min(state.getInt("editor.secondaryPage"), note.pages.size() - 1));
                    editorPanel = state.getString("editor.panel", "");
                    editorPanelFilter = state.getString("editor.panelFilter", "all");
                    panelSearch = state.getString("editor.panelSearch", "");
                    selectedLayerName = state.getString("editor.layer", "");
                    showEditor();
                    return;
                }
            }
        }
        showLibrary();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("library.favorite", searchFavoriteOnly);
        state.putBoolean("library.trash", searchTrash);
        state.putString("library.folder", selectedFolder);
        state.putString("library.tag", selectedTag);
        state.putString("library.search", search);
        state.putBoolean("library.grid", libraryGridMode);
        state.putString("library.sort", librarySort);
        state.putBoolean("library.select", librarySelectMode);
        state.putStringArrayList("library.selectedNotes", new ArrayList<>(selectedNoteIds));
        state.putString("editor.tool", selectedTool);
        state.putString("editor.shape", shape);
        state.putInt("editor.ink", ink);
        state.putFloat("editor.stroke", stroke);
        state.putFloat("editor.eraserWidth", eraserWidth);
        state.putBoolean("editor.penOnly", penOnly);
        if (!libraryMode && current != null) {
            state.putString("editor.note", current.id);
            state.putInt("editor.page", currentPage);
            state.putBoolean("editor.split", splitEditor);
            state.putInt("editor.secondaryPage", secondaryPage);
            state.putString("editor.panel", editorPanel);
            state.putString("editor.panelFilter", editorPanelFilter);
            state.putString("editor.panelSearch", panelSearch);
            state.putString("editor.layer", selectedLayerName);
        }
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
        root.addView(topBar(editor), new LinearLayout.LayoutParams(-1, dp(editor ? 44 : 52)));
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private View topBar(boolean editor) {
        LinearLayout bar = row();
        bar.setPadding(dp(8), dp(4), dp(8), dp(4));
        bar.setBackgroundColor(PANEL);
        if (editor) {
            addToolbarIcon(bar, "‹", "返回笔记库", v -> showLibrary());
            title = addText(bar, current.title, 17, v -> renameNote(), 0);
            title.setTextColor(TEXT);
            title.setTypeface(null, Typeface.BOLD);
            addToolbarIcon(bar, "⌗", "页面目录", v -> pageSidebar());
            addToolbarIcon(bar, "●", "录音", v -> startRecording());
            addToolbarIcon(bar, "▧", "插入图片", v -> pickImage());
            addToolbarIcon(bar, "⋯", "更多", this::editorMenu);
        } else {
            if (!isWideWindow()) addToolbarIcon(bar, "☰", "打开笔记库导航", v -> librarySidebar());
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
        if (!isWideWindow()) {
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
        }
        renderLibrary();
    }

    private void renderLibrary() {
        if (body.getChildCount() > 1) body.removeViews(1, body.getChildCount() - 1);
        LinearLayout workspace = row();
        workspace.setBackgroundColor(BG);
        int sidebarWidth = isWideWindow() ? getResources().getDimensionPixelSize(R.dimen.library_sidebar_width) : 0;
        if (sidebarWidth > 0) {
            workspace.addView(libraryNavigation(), new LinearLayout.LayoutParams(sidebarWidth, -1));
        }

        LinearLayout content = column();
        content.setPadding(dp(20), dp(14), dp(20), dp(16));
        TextView heading = addText(content, selectedTag.isEmpty()
                ? selectedFolder.isEmpty()
                    ? searchTrash ? "回收站" : searchFavoriteOnly ? "收藏" : "全部笔记"
                    : "__uncategorized__".equals(selectedFolder) ? "未分类" : selectedFolder
                : "# " + selectedTag, 24, null, -1);
        heading.setTextColor(TEXT);
        heading.setTypeface(null, Typeface.BOLD);

        LinearLayout controls = row();
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(0, dp(8), 0, dp(8));
        EditText query = new EditText(this);
        query.setSingleLine(true);
        query.setTextSize(14);
        query.setHint("搜索标题、文件夹或标签");
        query.setText(search);
        query.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                search = text.toString().trim();
                updateLibraryItems();
            }
            @Override public void afterTextChanged(Editable text) {}
        });
        controls.addView(query, new LinearLayout.LayoutParams(0, dp(44), 1));
        TextView layoutMode = addToolbarIcon(controls, libraryGridMode ? "▦" : "☷",
                libraryGridMode ? "切换为列表" : "切换为网格", v -> {
            libraryGridMode = !libraryGridMode;
            renderLibrary();
        });
        layoutMode.setTextColor(ACCENT);
        TextView sorting = addToolbarIcon(controls, "↕", "排序", this::sortLibraryMenu);
        sorting.setTextColor(TEXT);
        TextView selection = addToolbarIcon(controls, librarySelectMode ? "✓" : "☷",
                librarySelectMode ? "完成选择" : "选择笔记", v -> {
            librarySelectMode = !librarySelectMode;
            selectedNoteIds.clear();
            renderLibrary();
        });
        selection.setTextColor(librarySelectMode ? ACCENT : TEXT);
        content.addView(controls, new LinearLayout.LayoutParams(-1, dp(48)));

        libraryItems = column();
        content.addView(libraryItems, new LinearLayout.LayoutParams(-1, 0, 1));
        updateLibraryItems();
        workspace.addView(content, new LinearLayout.LayoutParams(0, -1, 1));
        body.addView(workspace, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private void updateLibraryItems() {
        if (libraryItems == null) return;
        libraryItems.removeAllViews();
        List<Notebook> notes = filteredNotes();
        if (notes.isEmpty()) {
            LinearLayout emptyState = column();
            emptyState.setGravity(Gravity.CENTER);
            TextView empty = addText(emptyState,
                    searchTrash ? "回收站是空的" : library.notes.isEmpty() ? "还没有笔记" : "没有匹配的笔记",
                    16, null, -1);
            empty.setTextColor(MUTED);
            empty.setGravity(Gravity.CENTER);
            if (!searchTrash && library.notes.isEmpty()) {
                Button create = button("＋  新建笔记", v -> createNamedNote(false), 152);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(152), dp(46));
                params.gravity = Gravity.CENTER_HORIZONTAL;
                params.topMargin = dp(14);
                emptyState.addView(create, params);
            }
            libraryItems.addView(emptyState, new LinearLayout.LayoutParams(-1, -1));
            return;
        }
        libraryItems.addView(libraryGridMode ? notebookGrid(notes) : notebookList(notes),
                new LinearLayout.LayoutParams(-1, 0, 1));
        if (librarySelectMode) {
            libraryItems.addView(bulkSelectionBar(), new LinearLayout.LayoutParams(-1, dp(52)));
        }
    }

    private int windowWidthDp() {
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Rect bounds = getWindowManager().getCurrentWindowMetrics().getBounds();
            return Math.round(bounds.width() / getResources().getDisplayMetrics().density);
        }
        return displayWidthDp();
    }

    private boolean isWideWindow() {
        return windowWidthDp() >= 600;
    }

    private int sidebarWidthDp() {
        return Math.round(getResources().getDimension(R.dimen.library_sidebar_width)
                / getResources().getDisplayMetrics().density);
    }

    private void sortLibraryMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        String[] labels = {"最近修改", "名称升序", "名称降序", "页数最多"};
        String[] values = {"modified", "title_asc", "title_desc", "pages"};
        for (int i = 0; i < labels.length; i++) {
            String value = values[i];
            menu.getMenu().add((librarySort.equals(value) ? "✓  " : "") + labels[i])
                    .setOnMenuItemClickListener(item -> {
                        librarySort = value;
                        updateLibraryItems();
                        return true;
                    });
        }
        menu.show();
    }

    private View bulkSelectionBar() {
        LinearLayout bar = row();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), 0, dp(8), 0);
        bar.setBackgroundColor(PANEL_RAISED);
        TextView count = addText(bar, "已选 " + selectedNoteIds.size() + " 本", 14, null, 0);
        count.setTextColor(TEXT);
        bar.addView(button("全选", v -> {
            for (Notebook note : filteredNotes()) selectedNoteIds.add(note.id);
            updateLibraryItems();
        }, 66));
        bar.addView(button("更多操作", this::bulkMenu, 94));
        return bar;
    }

    private void bulkMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        boolean allFavorite = !selectedNoteIds.isEmpty();
        for (Notebook note : library.notes) {
            if (selectedNoteIds.contains(note.id) && !note.favorite) allFavorite = false;
        }
        boolean favorite = !allFavorite;
        menu.getMenu().add(favorite ? "收藏所选笔记" : "取消所选收藏").setOnMenuItemClickListener(item -> {
            for (Notebook note : library.notes) {
                if (selectedNoteIds.contains(note.id)) note.favorite = favorite;
            }
            saveAsync();
            renderLibrary();
            return true;
        });
        menu.getMenu().add(searchTrash ? "恢复所选笔记" : "移到回收站").setOnMenuItemClickListener(item -> {
            for (Notebook note : library.notes) {
                if (selectedNoteIds.contains(note.id)) {
                    note.trashed = !searchTrash;
                    note.modified = System.currentTimeMillis();
                }
            }
            selectedNoteIds.clear();
            saveAsync();
            renderLibrary();
            return true;
        });
        menu.show();
    }

    private View notebookGrid(List<Notebook> notes) {
        android.widget.GridLayout grid = new android.widget.GridLayout(this);
        grid.setUseDefaultMargins(false);
        int contentWidth = windowWidthDp() - (isWideWindow() ? sidebarWidthDp() : 0) - 54;
        grid.setColumnCount(Math.max(1, Math.min(8, contentWidth / 166)));
        for (Notebook note : notes) grid.addView(noteCard(note));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(grid);
        return scroll;
    }

    private View notebookList(List<Notebook> notes) {
        LinearLayout list = column();
        list.setPadding(dp(8), dp(5), dp(8), dp(8));
        for (Notebook note : notes) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(112));
            params.bottomMargin = dp(5);
            list.addView(noteListItem(note), params);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        return scroll;
    }

    private View noteListItem(Notebook note) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(9), dp(6), dp(9), dp(6));
        item.setBackgroundColor(PANEL);
        item.setOnClickListener(v -> {
            if (librarySelectMode) toggleNoteSelection(note);
            else openNote(note);
        });
        PageThumbnail preview = new PageThumbnail(note.pages.get(0), -1, false);
        item.addView(preview, new LinearLayout.LayoutParams(dp(68), dp(88)));
        LinearLayout details = column();
        details.setGravity(Gravity.CENTER_VERTICAL);
        details.setPadding(dp(14), 0, dp(4), 0);
        TextView name = addText(details, note.title, 16, null, -1);
        name.setTextColor(TEXT);
        name.setTypeface(null, Typeface.BOLD);
        TextView metadata = addText(details, note.pages.size() + " 页 · " +
                (note.folder.isEmpty() ? "未分类" : note.folder) + " · " + ago(note.modified), 12, null, -1);
        metadata.setTextColor(MUTED);
        if (!note.tags.isEmpty()) {
            TextView tags = addText(details, note.tags.replace(',', ' '), 12, null, -1);
            tags.setTextColor(MUTED);
        }
        item.addView(details, new LinearLayout.LayoutParams(0, -1, 1));
        item.addView(button(librarySelectMode ? (selectedNoteIds.contains(note.id) ? "✓" : "○") : "⋯",
                v -> {
                    if (librarySelectMode) toggleNoteSelection(note);
                    else noteMenu(note, v);
                }, 48));
        return item;
    }

    private View libraryNavigation() {
        LinearLayout nav = column();
        nav.setPadding(dp(14), dp(12), dp(14), dp(10));
        nav.setBackgroundColor(PANEL);
        TextView sectionTitle = addText(nav, "笔记库", 18, null, -1);
        sectionTitle.setTextColor(TEXT);
        sectionTitle.setTypeface(null, Typeface.BOLD);
        sectionTitle.setPadding(dp(14), dp(3), dp(8), dp(12));
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout items = column();
        scroll.addView(items);
        nav.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        addNavItem(items, "▤  全部笔记", !searchFavoriteOnly && !searchTrash
                && selectedFolder.isEmpty() && selectedTag.isEmpty(), v -> {
            searchFavoriteOnly = false; searchTrash = false; selectedFolder = ""; selectedTag = ""; showLibrary();
        });
        addNavItem(items, "★  收藏", searchFavoriteOnly, v -> {
            searchFavoriteOnly = true; searchTrash = false; selectedFolder = ""; selectedTag = ""; showLibrary();
        });
        addNavItem(items, "⌁  未分类", "__uncategorized__".equals(selectedFolder), v -> {
            searchFavoriteOnly = false; searchTrash = false; selectedFolder = "__uncategorized__"; selectedTag = ""; renderLibrary();
        });
        addNavItem(items, "▱  回收站", searchTrash, v -> {
            searchFavoriteOnly = false; searchTrash = true; selectedFolder = ""; selectedTag = ""; showLibrary();
        });
        if (!library.folders.isEmpty()) {
            TextView foldersHeading = addText(items, "文件夹", 12, null, -1);
            foldersHeading.setTextColor(MUTED);
            foldersHeading.setPadding(dp(14), dp(16), dp(8), dp(4));
            for (String folder : library.folders) {
                addNavItem(items, "   ▫  " + folder, folder.equals(selectedFolder), v -> {
                    searchFavoriteOnly = false;
                    searchTrash = false;
                    selectedFolder = folder;
                    selectedTag = "";
                    renderLibrary();
                });
            }
        }
        ArrayList<String> tags = new ArrayList<>();
        for (Notebook note : library.notes) {
            for (String tag : note.tags.split(",")) {
                String value = tag.trim();
                if (!value.isEmpty() && !tags.contains(value)) tags.add(value);
            }
        }
        if (!tags.isEmpty()) {
            TextView tagsHeading = addText(items, "标签", 12, null, -1);
            tagsHeading.setTextColor(MUTED);
            tagsHeading.setPadding(dp(14), dp(16), dp(8), dp(4));
            for (String tag : tags) {
                addNavItem(items, "   #  " + tag, selectedTag.equals(tag), v -> {
                    searchFavoriteOnly = false;
                    searchTrash = false;
                    selectedFolder = "";
                    selectedTag = tag;
                    renderLibrary();
                });
            }
        }
        nav.addView(button("＋  新建文件夹", v -> folderDialog(), -1),
                new LinearLayout.LayoutParams(-1, dp(42)));
        addNavItem(nav, "⚙  设置", false, v -> settingsDialog());
        return nav;
    }

    private TextView addNavItem(LinearLayout parent, String label, boolean active, View.OnClickListener action) {
        TextView item = addText(parent, label, 15, action, -1);
        item.setTextColor(active ? ACCENT : TEXT);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(14), 0, dp(8), 0);
        GradientDrawable background = new GradientDrawable();
        background.setColor(active ? ACCENT_DIM : Color.TRANSPARENT);
        background.setCornerRadius(dp(7));
        item.setBackground(background);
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
            String query = search.toLowerCase(Locale.ROOT);
            if (!query.isEmpty() && !note.title.toLowerCase(Locale.ROOT).contains(query)
                    && !note.folder.toLowerCase(Locale.ROOT).contains(query)
                    && !note.tags.toLowerCase(Locale.ROOT).contains(query)) continue;
            result.add(note);
        }
        Comparator<Notebook> order = switch (librarySort) {
            case "title_asc" -> Comparator.comparing(n -> n.title.toLowerCase(Locale.ROOT));
            case "title_desc" -> Comparator.comparing((Notebook n) -> n.title.toLowerCase(Locale.ROOT)).reversed();
            case "pages" -> Comparator.comparingInt((Notebook n) -> n.pages.size()).reversed();
            default -> Comparator.comparingLong((Notebook n) -> n.modified).reversed();
        };
        result.sort(order);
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
        card.setPadding(0, 0, 0, dp(5));
        card.setOnClickListener(v -> {
            if (librarySelectMode) toggleNoteSelection(note);
            else openNote(note);
        });
        PageThumbnail preview = new PageThumbnail(note.pages.get(0), -1, false);
        preview.setBackgroundColor(Color.WHITE);
        boolean landscape = getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int previewWidth = landscape ? 146 : 130;
        int previewHeight = landscape ? 118 : 162;
        card.addView(preview, new LinearLayout.LayoutParams(dp(previewWidth), dp(previewHeight)));
        TextView name = addText(card, note.title, 14, null, -1);
        name.setTextColor(TEXT);
        name.setTypeface(null, Typeface.BOLD);
        name.setMaxLines(2);
        name.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView meta = addText(card, note.pages.size() + " 页 · " + ago(note.modified), 12, null, -1);
        meta.setTextColor(MUTED);
        meta.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout actions = row();
        if (librarySelectMode) {
            TextView selected = addText(actions, selectedNoteIds.contains(note.id) ? "✓ 已选择" : "○ 选择",
                    14, v -> toggleNoteSelection(note), -1);
            selected.setGravity(Gravity.CENTER);
            selected.setTextColor(selectedNoteIds.contains(note.id) ? ACCENT : MUTED);
        } else {
            TextView star = addText(actions, note.favorite ? "★" : "☆", 19, v -> {
                note.favorite = !note.favorite;
                note.modified = System.currentTimeMillis();
                saveAsync(); renderLibrary();
            }, 42);
            star.setGravity(Gravity.CENTER);
            star.setTextColor(note.favorite ? 0xffffc857 : MUTED);
            TextView more = addText(actions, "⋯", 21, v -> noteMenu(note, v), 42);
            more.setGravity(Gravity.CENTER);
        }
        actions.setGravity(Gravity.CENTER);
        card.addView(actions, new LinearLayout.LayoutParams(-1, dp(30)));
        android.widget.GridLayout.LayoutParams params = new android.widget.GridLayout.LayoutParams();
        params.width = dp(154);
        params.height = dp(280);
        params.setMargins(dp(0), dp(0), dp(0), dp(0));
        card.setLayoutParams(params);
        return card;
    }

    private void toggleNoteSelection(Notebook note) {
        if (!selectedNoteIds.add(note.id)) selectedNoteIds.remove(note.id);
        updateLibraryItems();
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
        editorPanelView = null;
        primaryCanvasTitle = null;
        secondaryCanvasTitle = null;
        board = new Board(this, this, (asset, page) -> {
            try { return media.bitmap(asset, page); } catch (IOException error) { return null; }
        });
        activeBoard = board;
        board.setBackgroundColor(PAPER_AREA);
        body.addView(editorTabs(), new LinearLayout.LayoutParams(-1, dp(38)));
        body.addView(editorTools(), new LinearLayout.LayoutParams(-1, dp(48)));
        loadPage();
        editorWorkspace = row();
        editorWorkspace.setBackgroundColor(PAPER_AREA);
        editorWorkspace.addView(pageStrip(), new LinearLayout.LayoutParams(dp(106), -1));
        if (splitEditor && current.pages.size() > 1) {
            secondaryPage = Math.max(0, Math.min(secondaryPage, current.pages.size() - 1));
            if (secondaryPage == currentPage) secondaryPage = (currentPage + 1) % current.pages.size();
            LinearLayout primary = editorCanvas("画布 1", board, currentPage);
            editorWorkspace.addView(primary, new LinearLayout.LayoutParams(0, -1, 1));
            secondaryBoard = new Board(this, this, (asset, page) -> {
                try { return media.bitmap(asset, page); } catch (IOException error) { return null; }
            });
            secondaryBoard.setBackgroundColor(PAPER_AREA);
            secondaryBoard.setPage(current.pages.get(secondaryPage));
            if (!selectedTool.equals("text") && !selectedTool.equals("image")) {
                secondaryBoard.setTool(selectedTool);
            }
            secondaryBoard.ink = ink;
            secondaryBoard.width = selectedTool.equals("erase") || selectedTool.equals("partial")
                    ? eraserWidth : stroke;
            secondaryBoard.shape = shape;
            secondaryBoard.penOnly = penOnly;
            LinearLayout secondary = editorCanvas("画布 2", secondaryBoard, secondaryPage);
            editorWorkspace.addView(secondary, new LinearLayout.LayoutParams(0, -1, 1));
        } else {
            splitEditor = false;
            secondaryBoard = null;
            editorWorkspace.addView(board, new LinearLayout.LayoutParams(0, -1, 1));
        }
        if (!editorPanel.isEmpty()) {
            editorPanelView = editorSidebar();
            editorWorkspace.addView(editorPanelView,
                    new LinearLayout.LayoutParams(editorPanelWidth(), -1));
        }
        body.addView(editorWorkspace, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(editorFooter(), new LinearLayout.LayoutParams(-1, dp(48)));
        status.setText(toolLabel(selectedTool));
        refreshTools();
    }

    private LinearLayout editorCanvas(String label, Board canvas, int pageIndex) {
        LinearLayout container = column();
        container.setBackgroundColor(PAPER_AREA);
        if (splitEditor) {
            TextView heading = addText(container, label + " · 第 " + (pageIndex + 1) + " 页", 12, null, -1);
            heading.setTextColor(MUTED);
            heading.setGravity(Gravity.CENTER);
            heading.setBackgroundColor(PANEL);
            if (label.equals("画布 1")) primaryCanvasTitle = heading;
            else secondaryCanvasTitle = heading;
            container.addView(canvas, new LinearLayout.LayoutParams(-1, 0, 1));
        } else {
            container.addView(canvas, new LinearLayout.LayoutParams(-1, -1));
        }
        return container;
    }

    private int editorPanelWidth() {
        int id = switch (editorPanel) {
            case "bookmarks" -> R.dimen.editor_sidebar_level_two_width;
            case "search" -> R.dimen.editor_sidebar_level_three_width;
            case "layers" -> R.dimen.editor_sidebar_level_four_width;
            default -> R.dimen.editor_sidebar_width;
        };
        int requested = getResources().getDimensionPixelSize(id);
        int defaultWidth = getResources().getDimensionPixelSize(R.dimen.editor_sidebar_width);
        return Math.min(requested, Math.max(defaultWidth, dp(windowWidthDp() - 480)));
    }

    private void updateEditorPanelLayout() {
        if (editorWorkspace == null) return;
        if (editorPanelView != null) {
            editorWorkspace.removeView(editorPanelView);
            editorPanelView = null;
        }
        editorPanelItems = null;
        if (!editorPanel.isEmpty()) {
            editorPanelView = editorSidebar();
            editorWorkspace.addView(editorPanelView,
                    new LinearLayout.LayoutParams(editorPanelWidth(), -1));
        }
    }

    private View editorSidebar() {
        if (editorPanel.equals("layers")) return layerSidebar();
        LinearLayout panel = column();
        panel.setPadding(dp(10), dp(8), dp(10), dp(8));
        panel.setBackgroundColor(PANEL);
        LinearLayout heading = row();
        TextView name = addText(heading, switch (editorPanel) {
            case "bookmarks" -> "书签";
            case "search" -> "查找页面";
            case "layers" -> "图层";
            default -> "页面目录";
        }, 18, null, 0);
        name.setTextColor(TEXT);
        name.setTypeface(null, Typeface.BOLD);
        heading.addView(button("×", v -> {
            editorPanel = "";
            updateEditorPanelLayout();
        }, 42));
        panel.addView(heading, new LinearLayout.LayoutParams(-1, dp(44)));
        LinearLayout navigation = row();
        addTab(navigation, "全部", editorPanelFilter.equals("all"), () -> {
            editorPanelFilter = "all";
            updateEditorPanelItems();
        });
        addTab(navigation, "书签", editorPanelFilter.equals("bookmarked"), () -> {
            editorPanelFilter = "bookmarked";
            updateEditorPanelItems();
        });
        addTab(navigation, "目录", editorPanelFilter.equals("titled"), () -> {
            editorPanelFilter = "titled";
            updateEditorPanelItems();
        });
        panel.addView(navigation, new LinearLayout.LayoutParams(-1, dp(42)));
        EditText query = new EditText(this);
        query.setSingleLine(true);
        query.setTextSize(14);
        query.setHint("搜索页面标题");
        query.setText(panelSearch);
        query.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                panelSearch = text.toString().trim();
                updateEditorPanelItems();
            }
            @Override public void afterTextChanged(Editable text) {}
        });
        panel.addView(query, new LinearLayout.LayoutParams(-1, dp(44)));
        editorPanelItems = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(editorPanelItems);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        panel.addView(button("＋ 新建页面", v -> addPage(), -1),
                new LinearLayout.LayoutParams(-1, dp(46)));
        updateEditorPanelItems();
        return panel;
    }

    private View layerSidebar() {
        LinearLayout panel = column();
        panel.setPadding(dp(10), dp(8), dp(10), dp(8));
        panel.setBackgroundColor(PANEL);
        LinearLayout heading = row();
        TextView name = addText(heading, "图层", 18, null, 0);
        name.setTextColor(TEXT);
        name.setTypeface(null, Typeface.BOLD);
        heading.addView(button("×", v -> {
            editorPanel = "";
            updateEditorPanelLayout();
        }, 42));
        panel.addView(heading, new LinearLayout.LayoutParams(-1, dp(44)));
        ScrollView scroll = new ScrollView(this);
        LinearLayout layers = column();
        List<Notebook.Layer> values = current.pages.get(currentPage).layers;
        for (int i = values.size() - 1; i >= 0; i--) {
            Notebook.Layer layer = values.get(i);
            LinearLayout item = row();
            item.setGravity(Gravity.CENTER_VERTICAL);
            if (layer == board.layer()) item.setBackgroundColor(ACCENT_DIM);
            TextView select = addText(item, layer.name, 14, v -> {
                selectedLayerName = layer.name;
                board.selectLayer(layer);
                activeBoard = board;
                for (int rowIndex = 0; rowIndex < layers.getChildCount(); rowIndex++) {
                    View rowView = layers.getChildAt(rowIndex);
                    Notebook.Layer rowLayer = values.get(values.size() - rowIndex - 1);
                    rowView.setBackgroundColor(rowLayer == layer ? ACCENT_DIM : Color.TRANSPARENT);
                }
            }, 0);
            select.setTextColor(TEXT);
            CheckBox visible = new CheckBox(this);
            visible.setText("显");
            visible.setTextSize(10);
            visible.setButtonTintList(android.content.res.ColorStateList.valueOf(
                    layer.visible ? ACCENT : MUTED));
            visible.setChecked(layer.visible);
            visible.setContentDescription("显示图层 " + layer.name);
            visible.setOnCheckedChangeListener((button, checked) -> {
                layer.visible = checked;
                board.invalidate();
                if (secondaryBoard != null) secondaryBoard.invalidate();
                saveAsync();
            });
            item.addView(visible, new LinearLayout.LayoutParams(dp(42), -1));
            CheckBox locked = new CheckBox(this);
            locked.setText("锁");
            locked.setTextSize(10);
            locked.setButtonTintList(android.content.res.ColorStateList.valueOf(
                    layer.locked ? ACCENT : MUTED));
            locked.setChecked(layer.locked);
            locked.setContentDescription("锁定图层 " + layer.name);
            locked.setOnCheckedChangeListener((button, checked) -> {
                layer.locked = checked;
                saveAsync();
            });
            item.addView(locked, new LinearLayout.LayoutParams(dp(42), -1));
            item.addView(button("⋯", v -> layerMenu(layer, v), 38));
            layers.addView(item, new LinearLayout.LayoutParams(-1, dp(50)));
        }
        scroll.addView(layers);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        panel.addView(button("＋ 新增图层", v -> {
            Notebook.Page page = current.pages.get(currentPage);
            Notebook.Layer layer = new Notebook.Layer(String.valueOf(page.layers.size() + 1));
            page.layers.add(layer);
            selectedLayerName = layer.name;
            board.selectLayer(layer);
            if (secondaryBoard != null && secondaryPage == currentPage) secondaryBoard.selectLayer(layer);
            saveAsync();
            updateEditorPanelLayout();
        }, -1), new LinearLayout.LayoutParams(-1, dp(46)));
        return panel;
    }

    private void layerMenu(Notebook.Layer layer, View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add("重命名图层").setOnMenuItemClickListener(item -> {
            EditText input = new EditText(this);
            input.setText(layer.name);
            new AlertDialog.Builder(this).setTitle("图层名称").setView(input)
                    .setNegativeButton("取消", null).setPositiveButton("保存", (dialog, which) -> {
                        String value = input.getText().toString().trim();
                        if (!value.isEmpty()) {
                            if (selectedLayerName.equals(layer.name)) selectedLayerName = value;
                            layer.name = value;
                        }
                        saveAsync();
                        if (editorPanel.equals("layers")) updateEditorPanelLayout();
                    }).show();
            return true;
        });
        if (current.pages.get(currentPage).layers.size() > 1) {
            menu.getMenu().add("删除图层").setOnMenuItemClickListener(item -> {
                new AlertDialog.Builder(this).setTitle("删除图层")
                        .setMessage("删除图层“" + layer.name + "”及其中的全部内容？")
                        .setNegativeButton("取消", null).setPositiveButton("删除", (dialog, which) -> {
                            Notebook.Page page = current.pages.get(currentPage);
                            page.layers.remove(layer);
                            Notebook.Layer replacement = page.layers.get(page.layers.size() - 1);
                            selectedLayerName = replacement.name;
                            if (board.layer() == layer) board.selectLayer(replacement);
                            if (secondaryBoard != null && secondaryPage == currentPage
                                    && secondaryBoard.layer() == layer) secondaryBoard.selectLayer(replacement);
                            saveAsync();
                            updateEditorPanelLayout();
                        }).show();
                return true;
            });
        }
        menu.show();
    }

    private void openEditorPanel(String panel) {
        editorPanel = panel;
        editorPanelFilter = panel.equals("bookmarks") ? "bookmarked" : "all";
        panelSearch = "";
        updateEditorPanelLayout();
    }

    private void updateEditorPanelItems() {
        if (editorPanelItems == null) return;
        editorPanelItems.removeAllViews();
        String query = panelSearch.toLowerCase(Locale.ROOT);
        for (int i = 0; i < current.pages.size(); i++) {
            int index = i;
            Notebook.Page page = current.pages.get(i);
            if (editorPanelFilter.equals("bookmarked") && !page.bookmarked) continue;
            if (editorPanelFilter.equals("titled") && page.title.isEmpty()) continue;
            if (!query.isEmpty() && !page.title.toLowerCase(Locale.ROOT).contains(query)
                    && !("第 " + (i + 1) + " 页").contains(query)) continue;
            LinearLayout item = row();
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(5), dp(5), dp(5), dp(5));
            if (index == currentPage) item.setBackgroundColor(ACCENT_DIM);
            item.addView(new PageThumbnail(page, index, index == currentPage),
                    new LinearLayout.LayoutParams(dp(52), dp(66)));
            TextView pageName = addText(item, (page.bookmarked ? "★ " : "")
                    + (page.title.isEmpty() ? "第 " + (index + 1) + " 页" : page.title), 14,
                    v -> selectEditorPage(index), 0);
            pageName.setTextColor(TEXT);
            pageName.setMaxLines(2);
            item.addView(button("⋯", v -> editorPageMenu(index, v), 40));
            item.setOnClickListener(v -> selectEditorPage(index));
            editorPanelItems.addView(item, new LinearLayout.LayoutParams(-1, dp(76)));
        }
        if (editorPanelItems.getChildCount() == 0) {
            TextView empty = addText(editorPanelItems, "没有匹配的页面", 14, null, -1);
            empty.setTextColor(MUTED);
            empty.setPadding(dp(10), dp(24), dp(10), dp(10));
        }
    }

    private void selectEditorPage(int page) {
        int previous = currentPage;
        currentPage = page;
        loadPage();
        if (splitEditor && secondaryPage == page && previous != page && secondaryBoard != null) {
            secondaryPage = previous;
            secondaryBoard.setPage(current.pages.get(secondaryPage));
            secondaryBoard.ink = ink;
            secondaryBoard.width = stroke;
            secondaryBoard.shape = shape;
            secondaryBoard.penOnly = penOnly;
        }
        if (primaryCanvasTitle != null) primaryCanvasTitle.setText("画布 1 · 第 " + (currentPage + 1) + " 页");
        if (secondaryCanvasTitle != null) secondaryCanvasTitle.setText("画布 2 · 第 " + (secondaryPage + 1) + " 页");
        rebuildPageStrip();
        updateEditorPanelItems();
    }

    private void editorPageMenu(int pageIndex, View anchor) {
        Notebook.Page page = current.pages.get(pageIndex);
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(page.bookmarked ? "移除书签" : "添加书签").setOnMenuItemClickListener(item -> {
            page.bookmarked = !page.bookmarked;
            saveAsync();
            rebuildPageStrip();
            updateEditorPanelItems();
            return true;
        });
        menu.getMenu().add("重命名页面").setOnMenuItemClickListener(item -> {
            EditText input = new EditText(this);
            input.setText(page.title);
            new AlertDialog.Builder(this).setTitle("页面标题").setView(input)
                    .setNegativeButton("取消", null).setPositiveButton("保存", (dialog, which) -> {
                        page.title = input.getText().toString().trim();
                        saveAsync();
                        updateEditorPanelItems();
                    }).show();
            return true;
        });
        if (current.pages.size() > 1) menu.getMenu().add("删除页面").setOnMenuItemClickListener(item -> {
            new AlertDialog.Builder(this).setTitle("删除页面")
                    .setMessage("删除“" + (page.title.isEmpty() ? "第 " + (pageIndex + 1) + " 页" : page.title) + "”？")
                    .setNegativeButton("取消", null).setPositiveButton("删除", (dialog, which) -> {
                        current.pages.remove(pageIndex);
                        if (currentPage > pageIndex) currentPage--;
                        else if (currentPage == pageIndex) currentPage = Math.min(pageIndex, current.pages.size() - 1);
                        if (secondaryPage > pageIndex) secondaryPage--;
                        else if (secondaryPage == pageIndex) secondaryPage = Math.min(pageIndex, current.pages.size() - 1);
                        showEditor();
                        saveAsync();
                    }).show();
            return true;
        });
        menu.show();
    }

    private View editorTabs() {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = row();
        tabs.setPadding(dp(8), 0, dp(8), 0);
        tabs.setBackgroundColor(PANEL);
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
            activeBoard.undo();
            saveAsync();
        }, 44);
        Button redo = button("↷", v -> {
            activeBoard.redo();
            saveAsync();
        }, 44);
        toolRow.addView(undo);
        toolRow.addView(redo);
        String[] tools = {"fountain", "pen", "calligraphy", "marker", "pencil", "brush", "laser",
                "erase", "partial", "select", "shape", "text", "image", "tape", "read", "hand"};
        for (String tool : tools) {
            String label = switch (tool) {
                case "fountain" -> "✒";
                case "pen" -> "✍";
                case "calligraphy" -> "书";
                case "marker" -> "▰";
                case "pencil" -> "✎";
                case "brush" -> "♢";
                case "laser" -> "⌁";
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
        TextView button = addText(row, label + "\n" + switch (tool) {
            case "fountain" -> "钢笔";
            case "pen" -> "圆珠";
            case "calligraphy" -> "书法";
            case "marker" -> "荧光笔";
            case "pencil" -> "铅笔";
            case "brush" -> "软笔";
            case "laser" -> "激光";
            case "erase" -> "整笔擦";
            case "partial" -> "局部擦";
            case "select" -> "套索";
            case "shape" -> "图形";
            case "text" -> "文字";
            case "image" -> "图片";
            case "tape" -> "胶带";
            case "read" -> "阅读";
            default -> "移动";
        }, 11, v -> {
            selectedTool = tool;
            if (tool.equals("text")) {
                status.setText(toolLabel(tool));
                refreshTools();
                promptText();
                return;
            }
            if (tool.equals("image")) {
                status.setText(toolLabel(tool));
                refreshTools();
                pickImage();
                return;
            }
            if (tool.equals("shape")) {
                refreshTools();
                shapeMenu(v);
                return;
            }
            if (tool.equals("erase")) {
                activateDrawingTool(tool);
                status.setText(toolLabel(tool));
                refreshTools();
                eraserMenu(v);
                return;
            }
            if (tool.equals("select")) {
                refreshTools();
                lassoMenu(v);
                return;
            }
            activateDrawingTool(tool);
            status.setText(toolLabel(tool));
            refreshTools();
        }, 65);
        button.setTag(tool);
        button.setGravity(Gravity.CENTER);
        button.setTextSize(11);
        button.setLineSpacing(0, 0.9f);
        button.setTextColor(tool.equals(selectedTool) ? ACCENT : MUTED);
        button.setBackgroundColor(tool.equals(selectedTool) ? ACCENT_DIM : Color.TRANSPARENT);
    }

    private String toolLabel(String tool) {
        return switch (tool) {
            case "fountain" -> "钢笔";
            case "pen" -> "圆珠笔";
            case "calligraphy" -> "书法笔";
            case "marker" -> "荧光笔";
            case "pencil" -> "铅笔";
            case "brush" -> "软笔";
            case "laser" -> "激光笔";
            case "erase" -> "橡皮擦";
            case "partial" -> "局部擦除";
            case "select" -> "套索";
            case "selectRect" -> "矩形套索";
            case "shape" -> "图形";
            case "text" -> "文字";
            case "image" -> "图片";
            case "tape" -> "胶带";
            case "read" -> "阅读模式";
            default -> "平移画布";
        };
    }

    private void activateDrawingTool(String tool) {
        configureDrawingTool(board, tool);
        if (secondaryBoard != null) configureDrawingTool(secondaryBoard, tool);
    }

    private void configureDrawingTool(Board target, String tool) {
        target.setTool(tool);
        target.ink = ink;
        target.width = tool.equals("erase") || tool.equals("partial") ? eraserWidth : stroke;
        target.shape = shape;
    }

    private void refreshTools() {
        if (toolRow == null) return;
        for (int i = 0; i < toolRow.getChildCount(); i++) {
            View child = toolRow.getChildAt(i);
            boolean selected = child.getTag() != null
                    && (child.getTag().equals(selectedTool)
                        || child.getTag().equals("select") && selectedTool.equals("selectRect"));
            if (child instanceof TextView text) text.setTextColor(selected ? ACCENT : MUTED);
            GradientDrawable background = new GradientDrawable();
            background.setColor(selected ? ACCENT_DIM : Color.TRANSPARENT);
            background.setCornerRadius(dp(8));
            child.setBackground(background);
        }
    }

    private View pageStrip() {
        pageStripScroll = new ScrollView(this);
        pageStripScroll.setVerticalScrollBarEnabled(false);
        pageStripScroll.setBackgroundColor(PANEL);
        rebuildPageStrip();
        return pageStripScroll;
    }

    private void rebuildPageStrip() {
        if (pageStripScroll == null) return;
        pageStripRow = column();
        pageStripRow.setPadding(dp(7), dp(8), dp(7), dp(8));
        pageStripRow.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        pageStripRow.setBackgroundColor(PANEL);
        TextView addPage = addText(pageStripRow, "＋", 21, v -> addPage(), -1);
        addPage.setGravity(Gravity.CENTER);
        addPage.setTextColor(ACCENT);
        addPage.setContentDescription("新建页面");
        addPage.setBackgroundColor(ACCENT_DIM);
        addPage.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(38)));
        for (int i = 0; i < current.pages.size(); i++) {
            int page = i;
            LinearLayout pageItem = column();
            pageItem.setGravity(Gravity.CENTER_HORIZONTAL);
            pageItem.setPadding(dp(3), dp(4), dp(3), dp(4));
            pageItem.setBackgroundColor(i == currentPage ? ACCENT_DIM : Color.TRANSPARENT);
            PageThumbnail thumbnail = new PageThumbnail(current.pages.get(i), i, i == currentPage);
            thumbnail.setContentDescription("第 " + (i + 1) + " 页"
                    + (current.pages.get(i).bookmarked ? "，已加书签" : ""));
            pageItem.addView(thumbnail, new LinearLayout.LayoutParams(dp(76), dp(100)));
            String pageName = current.pages.get(i).title;
            String pageLabelText = pageName.isEmpty() ? "第 " + (i + 1) + " 页" : pageName;
            if (current.pages.get(i).bookmarked) pageLabelText = "★ " + pageLabelText;
            TextView pageLabel = addText(pageItem, pageLabelText, 10, null, -1);
            pageLabel.setTextColor(i == currentPage ? ACCENT : MUTED);
            pageLabel.setGravity(Gravity.CENTER);
            pageLabel.setSingleLine(true);
            pageLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
            thumbnail.setOnClickListener(v -> {
                selectEditorPage(page);
            });
            pageLabel.setOnClickListener(v -> selectEditorPage(page));
            if (!pageName.isEmpty()) pageLabel.setContentDescription(pageName);
            pageItem.setOnClickListener(v -> selectEditorPage(page));
            pageItem.setOnLongClickListener(v -> {
                editorPageMenu(page, v);
                return true;
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.topMargin = dp(3);
            pageStripRow.addView(pageItem, params);
        }
        pageStripScroll.removeAllViews();
        pageStripScroll.addView(pageStripRow);
    }

    private View editorFooter() {
        LinearLayout footer = row();
        footer.setPadding(dp(8), dp(2), dp(8), dp(2));
        footer.setBackgroundColor(PANEL);
        status = addText(footer, "钢笔", 13, v -> {
            if (activeBoard != null && activeBoard.hasSelection()) selectionMenu(v);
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
        activeBoard = board;
        Notebook.Page page = current.pages.get(currentPage);
        board.setPage(page);
        if (!selectedTool.equals("text") && !selectedTool.equals("image")) {
            board.setTool(selectedTool);
        }
        for (Notebook.Layer layer : page.layers) {
            if (layer.name.equals(selectedLayerName)) {
                board.selectLayer(layer);
                break;
            }
        }
        selectedLayerName = board.layer().name;
        board.ink = ink;
        board.width = selectedTool.equals("erase") || selectedTool.equals("partial")
                ? eraserWidth : stroke;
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
        menu.getMenu().add("导出笔记…").setOnMenuItemClickListener(item -> {
            exportDialog();
            return true;
        });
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
            openEditorPanel("layers");
            return true;
        });
        menu.getMenu().add("页面目录").setOnMenuItemClickListener(item -> {
            pageSidebar();
            return true;
        });
        menu.getMenu().add("页面书签").setOnMenuItemClickListener(item -> {
            openEditorPanel("bookmarks");
            return true;
        });
        menu.getMenu().add("搜索页面").setOnMenuItemClickListener(item -> {
            openEditorPanel("search");
            return true;
        });
        menu.getMenu().add(splitEditor ? "关闭双画布" : "开启双画布").setOnMenuItemClickListener(item -> {
            if (current.pages.size() < 2 && !splitEditor) {
                Toast.makeText(this, "请先添加第二页", Toast.LENGTH_SHORT).show();
                return true;
            }
            if (!splitEditor && !isWideWindow()) {
                Toast.makeText(this, "请扩大窗口后开启双画布", Toast.LENGTH_SHORT).show();
                return true;
            }
            splitEditor = !splitEditor;
            secondaryPage = splitEditor ? (currentPage + 1) % current.pages.size() : currentPage;
            showEditor();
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
        int[] pages = format.equals("pdf") || format.equals("bitmapPdf")
                ? pageIndexes(current.pages.size()) : new int[]{page};
        startExportDocument(format, tape, page, pages);
    }

    private void exportDialog() {
        LinearLayout form = column();
        Spinner format = new Spinner(this);
        format.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"矢量 PDF", "位图 PDF", "页面 PNG", "GalaxyNote 文件"}));
        form.addView(format, new LinearLayout.LayoutParams(-1, dp(48)));
        Spinner range = new Spinner(this);
        range.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"整个笔记", "当前页面", "指定页面"}));
        form.addView(range, new LinearLayout.LayoutParams(-1, dp(48)));
        CheckBox includeTape = new CheckBox(this);
        includeTape.setText("在导出内容中显示胶带");
        includeTape.setChecked(true);
        form.addView(includeTape);
        new AlertDialog.Builder(this).setTitle("导出笔记").setView(form)
                .setNegativeButton("取消", null).setPositiveButton("继续", (dialog, which) -> {
                    String selectedFormat = switch (format.getSelectedItemPosition()) {
                        case 1 -> "bitmapPdf";
                        case 2 -> "png";
                        case 3 -> "archive";
                        default -> "pdf";
                    };
                    boolean tape = includeTape.isChecked();
                    int selection = range.getSelectedItemPosition();
                    if (selectedFormat.equals("archive")) {
                        startExportDocument(selectedFormat, tape, currentPage,
                                pageIndexes(current.pages.size()));
                    } else if (selection == 2) {
                        selectExportPages(selectedFormat, tape);
                    } else if (selection == 1 || selectedFormat.equals("png")) {
                        startExportDocument(selectedFormat, tape, currentPage, new int[]{currentPage});
                    } else {
                        startExportDocument(selectedFormat, tape, currentPage,
                                pageIndexes(current.pages.size()));
                    }
                }).show();
    }

    private void selectExportPages(String format, boolean tape) {
        String[] labels = new String[current.pages.size()];
        boolean[] checked = new boolean[current.pages.size()];
        for (int i = 0; i < labels.length; i++) {
            Notebook.Page page = current.pages.get(i);
            labels[i] = "第 " + (i + 1) + " 页" + (page.title.isEmpty() ? "" : " · " + page.title);
            checked[i] = i == currentPage;
        }
        if (format.equals("png")) {
            int[] selectedPage = {currentPage};
            new AlertDialog.Builder(this).setTitle("选择导出页面")
                    .setSingleChoiceItems(labels, currentPage, (dialog, index) -> selectedPage[0] = index)
                    .setNegativeButton("取消", null).setPositiveButton("导出", (dialog, which) ->
                            startExportDocument(format, tape, selectedPage[0], new int[]{selectedPage[0]}))
                    .show();
            return;
        }
        Set<Integer> selected = new HashSet<>();
        selected.add(currentPage);
        new AlertDialog.Builder(this).setTitle("选择导出页面")
                .setMultiChoiceItems(labels, checked, (dialog, index, isChecked) -> {
                    if (isChecked) selected.add(index);
                    else selected.remove(index);
                }).setNegativeButton("取消", null).setPositiveButton("导出", (dialog, which) -> {
                    if (selected.isEmpty()) {
                        Toast.makeText(this, "请至少选择一页", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    int[] pages = selected.stream().mapToInt(Integer::intValue).sorted().toArray();
                    startExportDocument(format, tape, pages[0], pages);
                }).show();
    }

    private int[] pageIndexes(int count) {
        int[] pages = new int[count];
        for (int i = 0; i < count; i++) pages[i] = i;
        return pages;
    }

    private void startExportDocument(String format, boolean tape, int page, int[] pages) {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        boolean pdf = format.equals("pdf") || format.equals("bitmapPdf");
        intent.setType(pdf ? "application/pdf" : format.equals("archive") ? "application/zip" : "image/png");
        intent.putExtra(Intent.EXTRA_TITLE, current.title + (pdf ? ".pdf" : format.equals("archive") ? ".galaxynote" : ".png"));
        startActivityForResult(intent, PICK_EXPORT);
        exportFormat = format;
        exportTape = tape;
        exportPage = page;
        exportPages = pages;
    }

    private String exportFormat;
    private boolean exportTape;
    private int exportPage;
    private int[] exportPages;
    private Board imageTargetBoard;
    private int imageTargetPage;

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
        exportPages = new int[]{index};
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
            activeBoard.editSelection(true);
            saveAsync();
            return true;
        });
        menu.getMenu().add("删除选区").setOnMenuItemClickListener(item -> {
            activeBoard.editSelection(false);
            saveAsync();
            return true;
        });
        menu.getMenu().add("取消选择").setOnMenuItemClickListener(item -> {
            activeBoard.clearSelection();
            return true;
        });
        menu.show();
    }

    private void lassoMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add("自由套索").setOnMenuItemClickListener(item -> {
            selectedTool = "selectRect";
            activateDrawingTool("select");
            status.setText("自由套索");
            refreshTools();
            return true;
        });
        menu.getMenu().add("矩形套索").setOnMenuItemClickListener(item -> {
            selectedTool = "select";
            activateDrawingTool("selectRect");
            status.setText("矩形套索");
            refreshTools();
            return true;
        });
        menu.show();
    }

    private void eraserMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add("整笔擦除").setOnMenuItemClickListener(item -> {
            selectedTool = "erase";
            activateDrawingTool("erase");
            status.setText("整笔擦除");
            refreshTools();
            return true;
        });
        menu.getMenu().add("局部擦除").setOnMenuItemClickListener(item -> {
            selectedTool = "partial";
            activateDrawingTool("partial");
            status.setText("局部擦除");
            refreshTools();
            return true;
        });
        menu.getMenu().add("调整橡皮大小…").setOnMenuItemClickListener(item -> {
            SeekBar eraserSize = new SeekBar(this);
            eraserSize.setMax(120);
            eraserSize.setProgress(Math.round(eraserWidth * 8));
            new AlertDialog.Builder(this).setTitle("橡皮大小").setView(eraserSize)
                    .setNegativeButton("取消", null).setPositiveButton("应用", (dialog, which) -> {
                        eraserWidth = Math.max(.5f, eraserSize.getProgress() / 8f);
                        if (selectedTool.equals("erase") || selectedTool.equals("partial")) {
                            if (board != null) board.width = eraserWidth;
                            if (secondaryBoard != null) secondaryBoard.width = eraserWidth;
                        }
                    }).show();
            return true;
        });
        menu.show();
    }

    private void pageSidebar() {
        editorPanel = editorPanel.equals("pages") ? "" : "pages";
        editorPanelFilter = "all";
        panelSearch = "";
        updateEditorPanelLayout();
    }

    private void promptText() {
        EditText input = new EditText(this);
        input.setHint("输入文字");
        new AlertDialog.Builder(this).setTitle("插入文字").setView(input)
                .setNegativeButton("取消", null).setPositiveButton("插入", (d, w) -> {
                    activeBoard.insert("text", input.getText().toString(), ink, Math.max(14, stroke * 5), 1);
                    saveAsync();
                }).show();
    }

    private void pickImage() {
        imageTargetBoard = activeBoard;
        imageTargetPage = activeBoard == secondaryBoard ? secondaryPage : currentPage;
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
                    penOnly = only.isChecked();
                    if (board != null) board.penOnly = penOnly;
                    if (secondaryBoard != null) secondaryBoard.penOnly = penOnly;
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
                    if (activeBoard != null) { activeBoard.width = stroke; activeBoard.ink = ink; }
                    if (secondaryBoard != null) { secondaryBoard.width = stroke; secondaryBoard.ink = ink; }
                }).show();
    }

    private void shapeMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        String[][] options = {{"矩形", "rect"}, {"圆形", "oval"}, {"直线", "line"}, {"箭头", "arrow"}, {"三角形", "triangle"}, {"表格", "table"}};
        for (String[] option : options) menu.getMenu().add(option[0]).setOnMenuItemClickListener(item -> {
            shape = option[1];
            selectedTool = "shape";
            activateDrawingTool("shape");
            status.setText(toolLabel("shape"));
            refreshTools();
            return true;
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
                    if (secondaryBoard != null && secondaryPage == currentPage) secondaryBoard.setPage(page);
                    rebuildPageStrip();
                    updateEditorPanelItems();
                    saveAsync();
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
            paint.setColor(selected ? ACCENT : 0xffd9dbe2);
            canvas.drawRoundRect(new RectF(dp(1), dp(1), getWidth() - dp(1),
                    getHeight() - footer), dp(3), dp(3), paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextSize(dp(11));
            paint.setColor(selected ? ACCENT : MUTED);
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
    public void focused(Board source) {
        activeBoard = source;
        selectedTool = source.tool;
        ink = source.ink;
        if (selectedTool.equals("erase") || selectedTool.equals("partial")) {
            eraserWidth = source.width;
        } else {
            stroke = source.width;
        }
        shape = source.shape;
        if (status != null) status.setText(toolLabel(selectedTool));
        refreshTools();
    }

    @Override
    public void changed() {
        current.modified = System.currentTimeMillis();
        saveAsync();
        if (status != null) status.setText(selectedTool.equals("erase") ? "橡皮" : "已保存");
    }

    @Override
    public void selectionChanged() {
        if (status != null && activeBoard != null && activeBoard.hasSelection()) status.setText("已选择");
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
                        Board target = imageTargetBoard == null ? board : imageTargetBoard;
                        Notebook.Page targetPage = current.pages.get(imageTargetPage);
                        List<Notebook.Mark> marks = target.layer().marks;
                        int markCount = marks.size();
                        target.insert("image", asset, 0xffffffff, 1, 1);
                        if (marks.size() == markCount) {
                            try {
                                File imageFile = library.asset(asset);
                                if (imageFile.exists() && !imageFile.delete()) imageFile.deleteOnExit();
                            } catch (IOException ignored) {}
                            Toast.makeText(this, "当前图层不可编辑", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        Notebook.Mark last = marks.get(marks.size() - 1);
                        last.points.clear();
                        float ratio = 1;
                        try {
                            Bitmap image = media.bitmap(asset, -1);
                            ratio = image.getWidth() / (float) image.getHeight();
                        } catch (IOException ignored) {}
                        float size = Math.min(targetPage.width * .66f, 460);
                        float x = (targetPage.width - size) * .5f;
                        float y = (targetPage.height - size / ratio) * .5f;
                        last.points.add(new Notebook.Sample(x, y, 1));
                        last.points.add(new Notebook.Sample(x + size, y + size / ratio, 1));
                        saveAsync(); target.invalidate();
                    });
                } catch (IOException error) { main.post(() -> Toast.makeText(this, "图片导入失败", Toast.LENGTH_LONG).show()); }
            });
        } else if (request == PICK_EXPORT) {
            io.execute(() -> {
                try {
                    media.export(uri, current, exportPage, exportPages, exportFormat, exportTape);
                    main.post(() -> Toast.makeText(this, "导出完成", Toast.LENGTH_SHORT).show());
                } catch (Exception error) { main.post(() -> Toast.makeText(this, "导出失败：" + error.getMessage(), Toast.LENGTH_LONG).show()); }
            });
        }
    }

    private void handleBack() {
        if (!libraryMode && !editorPanel.isEmpty()) {
            editorPanel = "";
            updateEditorPanelLayout();
        } else if (!libraryMode) {
            showLibrary();
        } else {
            finish();
        }
    }

    @SuppressLint("GestureBackNavigation")
    @Override
    public void onBackPressed() {
        handleBack();
    }

}
