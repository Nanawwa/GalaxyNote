package io.github.nanawwa.galaxynote;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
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
import android.view.WindowManager;
import android.view.WindowInsets;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.PopupMenu;
import android.widget.PopupWindow;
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
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity implements Board.Events {
    private int BG;
    private int PANEL;
    private int PANEL_RAISED;
    private int PAPER_AREA;
    private int TEXT;
    private int MUTED;
    private int ACCENT;
    private int ACCENT_DIM;
    private int DIVIDER;
    private int ICON;
    private int ICON_SECONDARY;
    private int POPUP_BG;
    private int DANGER;
    private boolean darkTheme;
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
    private boolean folderTreeExpanded = true;
    private boolean tagTreeExpanded = true;
    private final Set<String> expandedFolders = new HashSet<>();
    private final Set<String> expandedTags = new HashSet<>();
    private String selectedFolder = "";
    private String selectedTag = "";
    private String search = "";
    private String librarySort = "modified";
    private boolean libraryGridMode = true;
    private String libraryKindFilter = "all";
    private boolean allNotesExpanded = true;
    private boolean searchActive;
    private boolean librarySidebarCollapsed;
    private boolean librarySelectMode;
    private final Set<String> selectedNoteIds = new HashSet<>();
    private final ArrayList<String> openNoteIds = new ArrayList<>();
    private PopupWindow activePopup;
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
        applyTheme();
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false);
        window.setStatusBarColor(PANEL);
        window.setNavigationBarColor(PANEL);
        int systemUi = 0;
        if (!darkTheme && android.os.Build.VERSION.SDK_INT >= 23) systemUi |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (!darkTheme && android.os.Build.VERSION.SDK_INT >= 26) systemUi |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        window.getDecorView().setSystemUiVisibility(systemUi);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
        }
        library = new Library(this);
        media = new Media(getContentResolver(), library);
        try {
            library.load();
            library.ensureFolderPaths();
        } catch (Exception error) {
            Toast.makeText(this, "笔记库损坏，已启动空白库", Toast.LENGTH_LONG).show();
        }
        if (state != null) {
            searchFavoriteOnly = state.getBoolean("library.favorite");
            searchTrash = state.getBoolean("library.trash");
            folderTreeExpanded = state.getBoolean("library.folderTreeExpanded", true);
            tagTreeExpanded = state.getBoolean("library.tagTreeExpanded", true);
            ArrayList<String> savedExpandedFolders = state.getStringArrayList("library.expandedFolders");
            if (savedExpandedFolders != null) expandedFolders.addAll(savedExpandedFolders);
            ArrayList<String> savedExpandedTags = state.getStringArrayList("library.expandedTags");
            if (savedExpandedTags != null) expandedTags.addAll(savedExpandedTags);
            selectedFolder = state.getString("library.folder", "");
            selectedTag = state.getString("library.tag", "");
            search = state.getString("library.search", "");
            libraryGridMode = state.getBoolean("library.grid", true);
            libraryKindFilter = state.getString("library.kind", "all");
            allNotesExpanded = state.getBoolean("library.allExpanded", true);
            searchActive = state.getBoolean("library.searchActive", false);
            librarySidebarCollapsed = state.getBoolean("library.sidebarCollapsed", false);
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
            ArrayList<String> savedTabs = state.getStringArrayList("editor.tabs");
            if (savedTabs != null) openNoteIds.addAll(savedTabs);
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
        state.putBoolean("library.folderTreeExpanded", folderTreeExpanded);
        state.putBoolean("library.tagTreeExpanded", tagTreeExpanded);
        state.putStringArrayList("library.expandedFolders", new ArrayList<>(expandedFolders));
        state.putStringArrayList("library.expandedTags", new ArrayList<>(expandedTags));
        state.putString("library.folder", selectedFolder);
        state.putString("library.tag", selectedTag);
        state.putString("library.search", search);
        state.putBoolean("library.grid", libraryGridMode);
        state.putString("library.kind", libraryKindFilter);
        state.putBoolean("library.allExpanded", allNotesExpanded);
        state.putBoolean("library.searchActive", searchActive);
        state.putBoolean("library.sidebarCollapsed", librarySidebarCollapsed);
        state.putString("library.sort", librarySort);
        state.putBoolean("library.select", librarySelectMode);
        state.putStringArrayList("library.selectedNotes", new ArrayList<>(selectedNoteIds));
        state.putString("editor.tool", selectedTool);
        state.putString("editor.shape", shape);
        state.putInt("editor.ink", ink);
        state.putFloat("editor.stroke", stroke);
        state.putFloat("editor.eraserWidth", eraserWidth);
        state.putBoolean("editor.penOnly", penOnly);
        state.putStringArrayList("editor.tabs", new ArrayList<>(openNoteIds));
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

    private void applyTheme() {
        darkTheme = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if (darkTheme) {
            BG = 0xff171717;
            PANEL = 0xff242424;
            PANEL_RAISED = 0xff2d2d2d;
            PAPER_AREA = 0xff232323;
            TEXT = 0xe0ffffff;
            MUTED = 0xff9a9a9a;
            ACCENT_DIM = 0xff292a45;
            DIVIDER = 0x1fffffff;
            ICON = 0xe0ffffff;
            ICON_SECONDARY = 0xff9b9b9b;
            POPUP_BG = 0xff2a2a2a;
        } else {
            BG = 0xfff5f5f5;
            PANEL = 0xffffffff;
            PANEL_RAISED = 0xfff1f2f4;
            PAPER_AREA = 0xfff5f5f5;
            TEXT = 0xff202020;
            MUTED = 0xff6d6d6d;
            ACCENT_DIM = 0x14625aff;
            DIVIDER = 0x1f000000;
            ICON = 0xff202020;
            ICON_SECONDARY = 0xff777777;
            POPUP_BG = 0xffffffff;
        }
        ACCENT = getColor(R.color.gn_accent);
        DANGER = getColor(R.color.gn_error);
    }

    private void base(boolean editor) {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(editor ? PAPER_AREA : BG);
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
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private View topBar(boolean editor) {
        LinearLayout bar = row();
        bar.setPadding(dp(8), dp(4), dp(8), dp(4));
        bar.setBackgroundColor(PANEL);
        if (editor) {
            addImageButton(bar, R.drawable.ui_back, 40, ICON, "返回笔记库", v -> showLibrary());
            title = addText(bar, current.title, 17, v -> renameNote(), 0);
            title.setTextColor(TEXT);
            title.setTypeface(null, Typeface.BOLD);
            addImageButton(bar, R.drawable.ui_library, 40, ICON, "页面目录", v -> pageSidebar());
            addImageButton(bar, R.drawable.ui_mic, 40, ICON, "录音", v -> startRecording());
            addImageButton(bar, R.drawable.ui_import_image, 40, ICON, "插入图片", v -> pickImage());
            addImageButton(bar, R.drawable.ui_more, 40, ICON, "更多", this::editorMenu);
        }
        return bar;
    }

    private void showLibrary() {
        libraryMode = true;
        base(false);
        renderLibrary();
    }

    private void renderLibrary() {
        body.removeAllViews();
        LinearLayout workspace = row();
        workspace.setBackgroundColor(BG);
        int sidebarWidth = isWideWindow() ? getResources().getDimensionPixelSize(R.dimen.library_sidebar_width) : 0;
        if (sidebarWidth > 0 && !librarySidebarCollapsed) {
            workspace.addView(libraryNavigation(), new LinearLayout.LayoutParams(sidebarWidth, -1));
        }

        LinearLayout content = column();
        content.setBackgroundColor(BG);
        if (!isWideWindow()) content.addView(compactLibraryHeader(), new LinearLayout.LayoutParams(-1, dp(52)));
        content.addView(libraryContentHeader(), new LinearLayout.LayoutParams(-1, dp(76)));
        content.addView(libraryKindTabs(), new LinearLayout.LayoutParams(-1, dp(40)));
        if (searchActive || !search.isEmpty()) content.addView(librarySearchField(), new LinearLayout.LayoutParams(-1, dp(52)));
        if (librarySelectMode) content.addView(selectionActionBar(), new LinearLayout.LayoutParams(-1, dp(46)));
        libraryItems = column();
        content.addView(libraryItems, new LinearLayout.LayoutParams(-1, 0, 1));
        updateLibraryItems();
        workspace.addView(content, new LinearLayout.LayoutParams(0, -1, 1));
        body.addView(workspace, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private View compactLibraryHeader() {
        LinearLayout bar = row();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(4), 0, dp(4), 0);
        bar.setBackgroundColor(PANEL);
        addImageButton(bar, R.drawable.ui_expand_sidebar, 44, ICON, "打开笔记库导航", v -> librarySidebar());
        TextView brand = addText(bar, "GalaxyNote", 19, null, 0);
        brand.setTextColor(TEXT);
        brand.setTypeface(null, Typeface.BOLD);
        addImageButton(bar, R.drawable.ui_search, 42, ICON, "搜索笔记", v -> {
            searchActive = true;
            renderLibrary();
        });
        addImageButton(bar, R.drawable.ui_create_note, 42, ICON, "新建笔记", this::createNoteMenu);
        addImageButton(bar, R.drawable.ui_more, 42, ICON, "更多", this::libraryMenu);
        return bar;
    }

    private View libraryContentHeader() {
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(BG);
        if (isWideWindow() && librarySidebarCollapsed) {
            ImageView expand = iconButton(R.drawable.ui_expand_sidebar, 40, ICON, "展开侧栏", v -> {
                librarySidebarCollapsed = false;
                renderLibrary();
            });
            LinearLayout.LayoutParams expandParams = new LinearLayout.LayoutParams(dp(40), dp(40));
            expandParams.leftMargin = dp(12);
            expandParams.rightMargin = dp(4);
            header.addView(expand, expandParams);
        }
        TextView heading = addText(header,
                librarySelectMode ? "已选 " + selectedNoteIds.size() + " 本" : libraryTitle(),
                20, null, 0);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setTextColor(TEXT);
        heading.setPadding(dp(isWideWindow() && librarySidebarCollapsed ? 8 : 20), 0, dp(8), 0);
        heading.setSingleLine(true);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        if (librarySelectMode) {
            TextView done = compoundButton(0, "完成", Color.WHITE, Color.WHITE, 12,
                    v -> {
                        librarySelectMode = false;
                        selectedNoteIds.clear();
                        renderLibrary();
                    });
            done.setGravity(Gravity.CENTER);
            GradientDrawable bg = rounded(Color.WHITE, 8, ACCENT);
            done.setBackground(ripple(bg, ACCENT));
            LinearLayout.LayoutParams doneParams = new LinearLayout.LayoutParams(dp(62), dp(28));
            doneParams.rightMargin = dp(16);
            header.addView(done, doneParams);
            return header;
        }
        ImageView importButton = iconButton(R.drawable.ui_cloud, 40, ICON, "导入文件", v -> chooseImportFile());
        ImageView displayButton = iconButton(
                libraryGridMode ? R.drawable.ui_grid : R.drawable.ui_list, 40, ICON,
                libraryGridMode ? "切换为列表视图" : "切换为画廊视图", v -> {
                    libraryGridMode = !libraryGridMode;
                    renderLibrary();
                });
        ImageView sortButton = iconButton(R.drawable.ui_sort, 40, ICON, "排序", this::sortLibraryMenu);
        ImageView selectButton = iconButton(R.drawable.ui_select, 40, ICON, "批量管理", v -> {
            librarySelectMode = true;
            selectedNoteIds.clear();
            renderLibrary();
        });
        ImageView moreButton = iconButton(R.drawable.ui_more, 40, ICON, "更多操作", this::moreOperateMenu);
        ImageView[] buttons = {importButton, displayButton, sortButton, selectButton, moreButton};
        for (int i = 0; i < buttons.length; i++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(40), dp(40));
            params.rightMargin = dp(i == buttons.length - 1 ? 16 : 8);
            header.addView(buttons[i], params);
        }
        return header;
    }

    private View libraryKindTabs() {
        LinearLayout row = row();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(BG);
        row.setPadding(dp(24), 0, dp(24), 0);
        addLibraryKindTab(row, "全部", "all");
        addLibraryKindTab(row, "笔记", "note");
        addLibraryKindTab(row, "PDF", "pdf");
        return row;
    }

    private void addLibraryKindTab(LinearLayout parent, String label, String value) {
        boolean active = libraryKindFilter.equals(value);
        LinearLayout tab = column();
        tab.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView text = new TextView(this);
        text.setText(label);
        text.setTextSize(14);
        text.setGravity(Gravity.CENTER);
        text.setTextColor(active ? ACCENT : TEXT);
        if (active) text.setTypeface(null, Typeface.BOLD);
        tab.addView(text, new LinearLayout.LayoutParams(-1, 0, 1));
        View line = new View(this);
        line.setBackgroundColor(active ? ACCENT : Color.TRANSPARENT);
        tab.addView(line, new LinearLayout.LayoutParams(dp(72), dp(3)));
        tab.setOnClickListener(v -> {
            libraryKindFilter = value;
            renderLibrary();
        });
        parent.addView(tab, new LinearLayout.LayoutParams(dp(72), dp(40)));
    }

    private View librarySearchField() {
        LinearLayout holder = row();
        holder.setGravity(Gravity.CENTER_VERTICAL);
        holder.setPadding(dp(20), dp(3), dp(20), dp(5));
        holder.setBackgroundColor(BG);
        EditText query = new EditText(this);
        query.setSingleLine(true);
        query.setTextSize(14);
        query.setTextColor(TEXT);
        query.setHintTextColor(MUTED);
        query.setHint("搜索笔记名称或标签");
        query.setText(search);
        query.setPadding(dp(14), 0, dp(12), 0);
        query.setBackground(rounded(PANEL, 12, DIVIDER));
        query.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                search = text.toString().trim();
                updateLibraryItems();
            }
            @Override public void afterTextChanged(Editable text) {}
        });
        holder.addView(query, new LinearLayout.LayoutParams(0, dp(42), 1));
        ImageView close = iconButton(R.drawable.ui_close, 36, ICON_SECONDARY, "关闭搜索", v -> {
            search = "";
            searchActive = false;
            renderLibrary();
        });
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(dp(36), dp(36));
        closeParams.leftMargin = dp(6);
        holder.addView(close, closeParams);
        if (searchActive && search.isEmpty()) {
            query.requestFocus();
            query.postDelayed(() -> {
                InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (keyboard != null) keyboard.showSoftInput(query, InputMethodManager.SHOW_IMPLICIT);
            }, 120);
        }
        return holder;
    }

    private View selectionActionBar() {
        LinearLayout bar = row();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(20), dp(3), dp(20), dp(3));
        bar.setBackgroundColor(BG);
        LinearLayout surface = row();
        surface.setGravity(Gravity.CENTER_VERTICAL);
        surface.setPadding(dp(6), 0, dp(6), 0);
        surface.setBackground(rounded(PANEL_RAISED, 12, DIVIDER));
        surface.addView(compoundButton(R.drawable.ui_move, "移动", TEXT, ICON, 13,
                v -> moveSelectedNotes(), 70));
        surface.addView(compoundButton(R.drawable.ui_copy, "复制", TEXT, ICON, 13,
                v -> copySelectedNotes(), 70));
        surface.addView(compoundButton(R.drawable.ui_lock, "锁定", TEXT, ICON, 13,
                v -> toggleSelectedLock(), 70));
        surface.addView(compoundButton(R.drawable.ui_export, "导出", TEXT, ICON, 13,
                v -> exportSelectedNotes(), 70));
        surface.addView(compoundButton(R.drawable.ui_delete, "删除", DANGER, DANGER, 13,
                v -> trashSelectedNotes(), 70));
        surface.addView(compoundButton(R.drawable.ui_select, "全选", TEXT, ICON, 13,
                v -> selectAllVisibleNotes(), 78));
        bar.addView(surface, new LinearLayout.LayoutParams(-1, dp(40)));
        return bar;
    }

    private String libraryTitle() {
        if (searchActive && !search.isEmpty()) return "搜索";
        if (searchTrash) return "回收站";
        if (searchFavoriteOnly) return "收藏";
        if ("__uncategorized__".equals(selectedFolder)) return "未分类";
        if ("__folders__".equals(selectedFolder)) return "文件夹";
        if ("__untagged__".equals(selectedTag)) return "未标签";
        if ("__tags__".equals(selectedTag)) return "标签";
        if (!selectedFolder.isEmpty()) return treeName(selectedFolder);
        if (!selectedTag.isEmpty()) return treeName(selectedTag);
        return "全部笔记";
    }

    private void updateLibraryItems() {
        if (libraryItems == null) return;
        libraryItems.removeAllViews();
        List<Notebook> notes = filteredNotes();
        if (notes.isEmpty() && (searchTrash || searchActive || !search.isEmpty())) {
            LinearLayout emptyState = column();
            emptyState.setGravity(Gravity.CENTER);
            TextView empty = addText(emptyState, "暂无数据", 14, null, -1);
            empty.setTextColor(MUTED);
            empty.setGravity(Gravity.CENTER);
            libraryItems.addView(emptyState, new LinearLayout.LayoutParams(-1, -1));
            return;
        }
        libraryItems.addView(libraryGridMode ? notebookGrid(notes) : notebookList(notes),
                new LinearLayout.LayoutParams(-1, 0, 1));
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

    private LinearLayout popupSurface() {
        LinearLayout surface = column();
        surface.setPadding(0, dp(8), 0, dp(8));
        surface.setBackground(rounded(POPUP_BG, 12, DIVIDER));
        surface.setElevation(dp(10));
        return surface;
    }

    private void showPopup(View anchor, LinearLayout surface, int widthDp, boolean alignEnd) {
        dismissActivePopup();
        PopupWindow popup = new PopupWindow(surface, dp(widthDp), -2, true);
        popup.setOutsideTouchable(true);
        popup.setFocusable(true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setElevation(dp(12));
        popup.setOnDismissListener(() -> {
            if (activePopup == popup) activePopup = null;
        });
        activePopup = popup;
        int x = alignEnd ? -dp(Math.max(0, widthDp - 40)) : 0;
        popup.showAsDropDown(anchor, x, dp(4));
    }

    private void dismissActivePopup() {
        if (activePopup != null) {
            PopupWindow popup = activePopup;
            activePopup = null;
            popup.dismiss();
        }
    }

    private TextView popupHeader(LinearLayout surface, String text) {
        TextView header = new TextView(this);
        header.setText(text);
        header.setTextSize(12);
        header.setTextColor(TEXT);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setSingleLine(true);
        header.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.setPadding(dp(16), 0, dp(16), 0);
        surface.addView(header, new LinearLayout.LayoutParams(-1, dp(38)));
        return header;
    }

    private void popupDivider(LinearLayout surface, int marginStartDp) {
        View divider = new View(this);
        divider.setBackgroundColor(DIVIDER);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.5f)));
        params.leftMargin = dp(marginStartDp);
        surface.addView(divider, params);
    }

    private TextView popupItem(LinearLayout surface, int iconRes, String label,
                               int textColor, int iconColor, int textSizeDp, Runnable action) {
        TextView item = new TextView(this);
        item.setText(label);
        item.setTextSize(textSizeDp);
        item.setTextColor(textColor);
        item.setSingleLine(true);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(16), 0, dp(16), 0);
        Drawable icon = iconRes == 0 ? new ColorDrawable(Color.TRANSPARENT)
                : getDrawable(iconRes).mutate();
        icon.setBounds(0, 0, dp(24), dp(24));
        icon.setTint(iconRes == 0 ? Color.TRANSPARENT : iconColor);
        item.setCompoundDrawables(icon, null, null, null);
        item.setCompoundDrawablePadding(dp(12));
        item.setBackground(ripple(null, 0x22625aff));
        item.setOnClickListener(v -> {
            dismissActivePopup();
            action.run();
        });
        surface.addView(item, new LinearLayout.LayoutParams(-1, dp(50)));
        return item;
    }

    private void sortLibraryMenu(View anchor) {
        LinearLayout surface = popupSurface();
        String[][] options = {
                {"修改时间（从近到远）", "modified_desc"},
                {"修改时间（从远到近）", "modified_asc"},
                {"创建时间（从近到远）", "created_desc"},
                {"创建时间（从远到近）", "created_asc"},
                {"名称（A-Z）", "title_asc"},
                {"名称（Z-A）", "title_desc"},
                {"自定义", "manual"}
        };
        String current = normalizedSort();
        for (int i = 0; i < options.length; i++) {
            String value = options[i][1];
            boolean selected = current.equals(value);
            popupItem(surface, R.drawable.ui_check_circle, options[i][0], TEXT,
                    selected ? ACCENT : Color.TRANSPARENT, 14, () -> {
                        librarySort = value;
                        updateLibraryItems();
                    });
        }
        showPopup(anchor, surface, 240, true);
    }

    private String normalizedSort() {
        if ("modified".equals(librarySort) || "pages".equals(librarySort)) return "modified_desc";
        return librarySort;
    }

    private String sortLabel() {
        return switch (normalizedSort()) {
            case "modified_asc" -> "修改时间（从远到近）";
            case "created_desc" -> "创建时间（从近到远）";
            case "created_asc" -> "创建时间（从远到近）";
            case "title_asc" -> "名称（A-Z）";
            case "title_desc" -> "名称（Z-A）";
            case "manual" -> "自定义";
            default -> "修改时间（从近到远）";
        };
    }

    private void moreOperateMenu(View anchor) {
        LinearLayout surface = popupSurface();
        popupItem(surface, libraryGridMode ? R.drawable.ui_grid : R.drawable.ui_list,
                libraryGridMode ? "画廊视图" : "列表视图", TEXT, ICON, 14, () -> {
                    libraryGridMode = !libraryGridMode;
                    renderLibrary();
                });
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_sort, sortLabel(), TEXT, ICON, 14,
                () -> sortLibraryMenu(anchor));
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_select, "批量管理", TEXT, ICON, 14, () -> {
            librarySelectMode = true;
            selectedNoteIds.clear();
            renderLibrary();
        });
        showPopup(anchor, surface, 240, true);
    }

    private void chooseImportFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/pdf", "image/*", "application/zip", "application/octet-stream"});
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, PICK_IMPORT);
    }

    private void chooseImportImage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, PICK_IMPORT);
    }

    private ArrayList<Notebook> selectedNotes() {
        ArrayList<Notebook> result = new ArrayList<>();
        for (Notebook note : library.notes) {
            if (selectedNoteIds.contains(note.id)) result.add(note);
        }
        return result;
    }

    private void selectAllVisibleNotes() {
        for (Notebook note : filteredNotes()) selectedNoteIds.add(note.id);
        renderLibrary();
    }

    private void moveSelectedNotes() {
        ArrayList<Notebook> notes = selectedNotes();
        if (notes.isEmpty()) return;
        showMoveNotesDialog(notes);
    }

    private void showMoveNotesDialog(ArrayList<Notebook> notes) {
        library.ensureFolderPaths();
        ArrayList<String> destinations = new ArrayList<>();
        destinations.add("");
        destinations.addAll(library.folders);
        String[] labels = new String[destinations.size()];
        for (int i = 0; i < destinations.size(); i++) {
            labels[i] = destinations.get(i).isEmpty() ? "未分类" : destinations.get(i);
        }
        new AlertDialog.Builder(this).setTitle("移动至")
                .setItems(labels, (dialog, which) -> {
                    String destination = destinations.get(which);
                    for (Notebook note : notes) {
                        note.folder = destination;
                        note.modified = System.currentTimeMillis();
                    }
                    library.ensureFolderPaths();
                    selectedNoteIds.clear();
                    librarySelectMode = false;
                    saveAsync();
                    renderLibrary();
                }).show();
    }

    private void copySelectedNotes() {
        ArrayList<Notebook> notes = selectedNotes();
        if (notes.isEmpty()) return;
        for (Notebook note : notes) {
            Notebook copy = note.duplicate();
            int index = library.notes.indexOf(note);
            library.notes.add(Math.min(library.notes.size(), index + 1), copy);
        }
        selectedNoteIds.clear();
        librarySelectMode = false;
        saveAsync();
        Toast.makeText(this, "已复制 " + notes.size() + " 本笔记", Toast.LENGTH_SHORT).show();
        renderLibrary();
    }

    private void toggleSelectedLock() {
        ArrayList<Notebook> notes = selectedNotes();
        if (notes.isEmpty()) return;
        boolean lock = false;
        for (Notebook note : notes) {
            if (!note.locked) {
                lock = true;
                break;
            }
        }
        for (Notebook note : notes) note.locked = lock;
        if (current != null && notes.contains(current)) {
            if (board != null) board.locked = lock;
            if (secondaryBoard != null) secondaryBoard.locked = lock;
        }
        saveAsync();
        renderLibrary();
    }

    private void exportSelectedNotes() {
        ArrayList<Notebook> notes = selectedNotes();
        if (notes.size() == 1) {
            current = notes.get(0);
            currentPage = Math.max(0, Math.min(current.openedPage, current.pages.size() - 1));
            exportDialog();
        } else if (notes.isEmpty()) {
            Toast.makeText(this, "请选择笔记", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "一次只能导出一本笔记，请保留一项选择", Toast.LENGTH_SHORT).show();
        }
    }

    private void trashSelectedNotes() {
        ArrayList<Notebook> notes = selectedNotes();
        if (notes.isEmpty()) return;
        if (!searchTrash) {
            long now = System.currentTimeMillis();
            for (Notebook note : notes) {
                note.trashed = true;
                note.modified = now;
            }
            selectedNoteIds.clear();
            librarySelectMode = false;
            saveAsync();
            renderLibrary();
            return;
        }
        new AlertDialog.Builder(this).setTitle("彻底删除")
                .setMessage("彻底删除所选 " + notes.size() + " 本笔记？此操作不可恢复。")
                .setNegativeButton("取消", null)
                .setPositiveButton("彻底删除", (dialog, which) -> {
                    library.notes.removeAll(notes);
                    selectedNoteIds.clear();
                    librarySelectMode = false;
                    saveAsync();
                    renderLibrary();
                }).show();
    }

    private View notebookGrid(List<Notebook> notes) {
        android.widget.GridLayout grid = new android.widget.GridLayout(this);
        grid.setUseDefaultMargins(false);
        grid.setBackgroundColor(BG);
        grid.setPadding(dp(20), dp(16), dp(20), dp(24));
        int contentWidth = windowWidthDp() - (isWideWindow() ? sidebarWidthDp() : 0) - 40;
        int columns = Math.max(1, Math.min(8, (contentWidth + 18) / 172));
        grid.setColumnCount(columns);
        boolean showCreate = !searchTrash && !searchActive && search.isEmpty();
        if (showCreate) grid.addView(createCard());
        for (Notebook note : notes) grid.addView(noteCard(note));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(grid);
        return scroll;
    }

    private View notebookList(List<Notebook> notes) {
        LinearLayout list = column();
        list.setPadding(dp(20), dp(16), dp(20), dp(24));
        list.setBackgroundColor(BG);
        boolean showCreate = !searchTrash && !searchActive && search.isEmpty();
        if (showCreate) {
            list.addView(createListCard(), new LinearLayout.LayoutParams(-1, dp(112)));
        }
        for (Notebook note : notes) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(112));
            list.addView(noteListItem(note), params);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(list);
        return scroll;
    }

    private View noteListItem(Notebook note) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(0, dp(4), 0, dp(4));
        item.setBackground(ripple(null, 0x14625aff));
        item.setOnClickListener(v -> {
            if (librarySelectMode) toggleNoteSelection(note);
            else openNote(note);
        });
        FrameLayout thumbHolder = new FrameLayout(this);
        Notebook.Page first = note.pages.get(0);
        boolean landscape = first.width >= first.height;
        PageThumbnail preview = new PageThumbnail(first, -1, false);
        int previewContext = "note".equals(note.kind) ? note.cover : Color.WHITE;
        preview.setBackground(rounded(previewContext, 4, DIVIDER));
        preview.setClipToOutline(true);
        preview.setElevation(dp(2));
        FrameLayout.LayoutParams thumbParams = landscape
                ? new FrameLayout.LayoutParams(dp(80), dp(64), Gravity.CENTER)
                : new FrameLayout.LayoutParams(dp(64), dp(80), Gravity.CENTER);
        thumbHolder.addView(preview, thumbParams);
        if (librarySelectMode) {
            TextView check = selectionBadge(selectedNoteIds.contains(note.id));
            FrameLayout.LayoutParams checkParams = new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.BOTTOM | Gravity.END);
            checkParams.rightMargin = dp(2);
            checkParams.bottomMargin = dp(2);
            thumbHolder.addView(check, checkParams);
        }
        item.addView(thumbHolder, new LinearLayout.LayoutParams(dp(80), -1));
        LinearLayout details = column();
        details.setGravity(Gravity.CENTER_VERTICAL);
        details.setPadding(dp(14), 0, dp(4), 0);
        TextView name = new TextView(this);
        name.setText(note.title);
        name.setTextSize(14);
        name.setTextColor(TEXT);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        details.addView(name, new LinearLayout.LayoutParams(-1, dp(30)));
        TextView metadata = new TextView(this);
        metadata.setText(note.pages.size() + " 页 · " + formatNoteDate(note.modified));
        metadata.setTextSize(10);
        metadata.setTextColor(MUTED);
        details.addView(metadata, new LinearLayout.LayoutParams(-1, dp(24)));
        if (!note.tags.isEmpty()) {
            TextView tags = new TextView(this);
            tags.setText("#" + note.tags.replace(",", "  #"));
            tags.setTextSize(10);
            tags.setTextColor(ACCENT);
            tags.setSingleLine(true);
            tags.setEllipsize(android.text.TextUtils.TruncateAt.END);
            details.addView(tags, new LinearLayout.LayoutParams(-1, dp(22)));
        }
        item.addView(details, new LinearLayout.LayoutParams(0, -1, 1));
        ImageView option = iconButton(
                librarySelectMode && selectedNoteIds.contains(note.id)
                        ? R.drawable.ui_check_circle : R.drawable.ui_chevron_down,
                36, librarySelectMode && selectedNoteIds.contains(note.id) ? ACCENT : ICON_SECONDARY,
                "笔记操作", v -> {
                    if (librarySelectMode) toggleNoteSelection(note);
                    else noteMenu(note, v);
                });
        item.addView(option, new LinearLayout.LayoutParams(dp(36), dp(36)));
        return item;
    }

    private View createCard() {
        LinearLayout card = column();
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(4), 0, dp(4), dp(4));
        FrameLayout holder = new FrameLayout(this);
        View box = new View(this);
        GradientDrawable dashed = new GradientDrawable();
        dashed.setColor(ACCENT_DIM);
        dashed.setCornerRadius(dp(8));
        dashed.setStroke(dp(1.2f), ACCENT, dp(4), dp(4));
        box.setBackground(dashed);
        holder.addView(box, new FrameLayout.LayoutParams(dp(130), dp(162)));
        TextView plus = new TextView(this);
        plus.setText("+");
        plus.setTextSize(42);
        plus.setTextColor(ACCENT);
        plus.setGravity(Gravity.CENTER);
        holder.addView(plus, new FrameLayout.LayoutParams(dp(130), dp(162)));
        LinearLayout.LayoutParams holderParams = new LinearLayout.LayoutParams(dp(130), dp(162));
        holderParams.topMargin = dp(12);
        card.addView(holder, holderParams);
        TextView title = new TextView(this);
        title.setText("新建");
        title.setTextSize(14);
        title.setTextColor(ACCENT);
        title.setGravity(Gravity.CENTER);
        card.addView(title, new LinearLayout.LayoutParams(-1, dp(36)));
        TextView hint = new TextView(this);
        hint.setText("轻点两下，创建快捷笔记");
        hint.setTextSize(10);
        hint.setTextColor(MUTED);
        hint.setGravity(Gravity.CENTER);
        hint.setMaxLines(1);
        card.addView(hint, new LinearLayout.LayoutParams(-1, dp(20)));
        card.setOnClickListener(v -> createNamedNote(false));
        card.setTag("create");
        android.widget.GridLayout.LayoutParams params = new android.widget.GridLayout.LayoutParams();
        params.width = 0;
        params.height = dp(280);
        params.columnSpec = android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f);
        card.setLayoutParams(params);
        return card;
    }

    private View createListCard() {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(0, dp(4), 0, dp(4));
        item.setBackground(ripple(null, 0x14625aff));
        FrameLayout holder = new FrameLayout(this);
        View thumb = new View(this);
        GradientDrawable dashed = new GradientDrawable();
        dashed.setColor(ACCENT_DIM);
        dashed.setCornerRadius(dp(4));
        dashed.setStroke(dp(1.2f), ACCENT, dp(4), dp(4));
        thumb.setBackground(dashed);
        holder.addView(thumb, new FrameLayout.LayoutParams(dp(64), dp(80), Gravity.CENTER));
        TextView plus = new TextView(this);
        plus.setText("+");
        plus.setTextSize(26);
        plus.setTextColor(ACCENT);
        plus.setGravity(Gravity.CENTER);
        holder.addView(plus, new FrameLayout.LayoutParams(dp(64), dp(80), Gravity.CENTER));
        item.addView(holder, new LinearLayout.LayoutParams(dp(80), -1));
        LinearLayout details = column();
        details.setGravity(Gravity.CENTER_VERTICAL);
        details.setPadding(dp(14), 0, dp(4), 0);
        TextView title = new TextView(this);
        title.setText("新建");
        title.setTextSize(14);
        title.setTextColor(ACCENT);
        details.addView(title, new LinearLayout.LayoutParams(-1, dp(30)));
        TextView hint = new TextView(this);
        hint.setText("轻点两下，创建快捷笔记");
        hint.setTextSize(10);
        hint.setTextColor(MUTED);
        details.addView(hint, new LinearLayout.LayoutParams(-1, dp(22)));
        item.addView(details, new LinearLayout.LayoutParams(0, -1, 1));
        item.setOnClickListener(v -> createNamedNote(false));
        return item;
    }

    private TextView selectionBadge(boolean selected) {
        TextView check = new TextView(this);
        check.setText(selected ? "✓" : "");
        check.setTextSize(13);
        check.setTextColor(Color.WHITE);
        check.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(ACCENT);
        check.setBackground(bg);
        check.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
        return check;
    }

    private View libraryNavigation() {
        LinearLayout nav = column();
        nav.setBackgroundColor(PANEL);
        nav.addView(sidebarHeader(), new LinearLayout.LayoutParams(-1, dp(76)));
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout items = column();
        items.setPadding(0, 0, 0, dp(20));
        scroll.addView(items);
        nav.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        addSearchRow(items);
        library.ensureFolderPaths();
        library.ensureTagPaths();
        addAllNotesTree(items);
        addSidebarDivider(items, dp(20), dp(20));
        addTrashRow(items);
        addSidebarDivider(items, dp(20), dp(20));
        addTreeRootRow(items, "文件夹", false);
        if (folderTreeExpanded) {
            addTreeEntries(items, library.folders, expandedFolders, false, "", 1);
        }
        addTreeRootRow(items, "标签", true);
        if (tagTreeExpanded) {
            addTreeEntries(items, library.tags, expandedTags, true, "", 1);
        }
        return nav;
    }

    private View sidebarHeader() {
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(26), dp(16), dp(10));
        header.setBackgroundColor(PANEL);
        ImageView avatar = new ImageView(this);
        avatar.setImageResource(R.drawable.ic_galaxy_note);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setBackground(oval(PANEL_RAISED));
        avatar.setClipToOutline(true);
        avatar.setContentDescription("GalaxyNote");
        header.addView(avatar, new LinearLayout.LayoutParams(dp(32), dp(32)));
        Space spacer = new Space(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        addImageButton(header, R.drawable.ui_expand_sidebar, 40, ICON, "收起侧栏", v -> {
            if (isWideWindow()) {
                librarySidebarCollapsed = true;
                renderLibrary();
            } else {
                librarySidebar();
            }
        });
        ImageView settings = iconButton(R.drawable.ui_settings, 40, ICON, "设置", v -> settingsDialog());
        LinearLayout.LayoutParams settingsParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        settingsParams.leftMargin = dp(8);
        header.addView(settings, settingsParams);
        ImageView libraryButton = iconButton(R.drawable.ui_library, 40, ICON, "导入与管理", this::libraryMenu);
        LinearLayout.LayoutParams libraryParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        libraryParams.leftMargin = dp(10);
        header.addView(libraryButton, libraryParams);
        return header;
    }

    private void addSearchRow(LinearLayout parent) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(20), 0, dp(20), 0);
        item.setBackground(ripple(null, 0x14625aff));
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ui_search);
        icon.setColorFilter(ICON);
        item.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView label = new TextView(this);
        label.setText("搜索");
        label.setTextSize(16);
        label.setTextColor(TEXT);
        label.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(-1, -1);
        labelParams.leftMargin = dp(8);
        item.addView(label, labelParams);
        item.setOnClickListener(v -> {
            searchActive = true;
            if (!isWideWindow()) {
                showLibrary();
                return;
            }
            renderLibrary();
        });
        parent.addView(item, new LinearLayout.LayoutParams(-1, dp(48)));
    }

    private void addAllNotesTree(LinearLayout parent) {
        boolean active = !searchFavoriteOnly && !searchTrash
                && selectedFolder.isEmpty() && selectedTag.isEmpty();
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(20), 0, dp(8), 0);
        item.setBackgroundColor(active ? ACCENT_DIM : Color.TRANSPARENT);
        Drawable iconDrawable = getDrawable(R.drawable.ui_book_set).mutate();
        iconDrawable.setTint(active ? ACCENT : ICON);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(iconDrawable);
        item.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView label = new TextView(this);
        label.setText("全部笔记");
        label.setTextSize(16);
        label.setTextColor(active ? ACCENT : TEXT);
        label.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -1, 1);
        labelParams.leftMargin = dp(8);
        item.addView(label, labelParams);
        TextView count = new TextView(this);
        count.setText(String.valueOf(activeNoteCount()));
        count.setTextSize(12);
        count.setTextColor(MUTED);
        count.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        item.addView(count, new LinearLayout.LayoutParams(dp(44), -1));
        ImageView expand = iconButton(allNotesExpanded ? R.drawable.ui_chevron_down : R.drawable.ui_chevron_right,
                40, ICON_SECONDARY, allNotesExpanded ? "收起全部笔记" : "展开全部笔记", v -> {
                    allNotesExpanded = !allNotesExpanded;
                    renderLibrary();
                });
        item.addView(expand, new LinearLayout.LayoutParams(dp(40), dp(48)));
        item.setOnClickListener(v -> selectAllNotes());
        parent.addView(item, new LinearLayout.LayoutParams(-1, dp(48)));
        if (allNotesExpanded) {
            addSpecialRow(parent, "未分类", R.drawable.ui_uncategorized,
                    "__uncategorized__".equals(selectedFolder), uncategorizedCount(),
                    v -> selectSpecialFolder("__uncategorized__"));
            addSpecialRow(parent, "未标签", R.drawable.ui_untagged,
                    "__untagged__".equals(selectedTag), untaggedCount(),
                    v -> selectSpecialTag("__untagged__"));
        }
    }

    private void addSpecialRow(LinearLayout parent, String labelText, int iconRes,
                               boolean active, int countValue, View.OnClickListener action) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(36), 0, dp(48), 0);
        item.setBackgroundColor(active ? ACCENT_DIM : Color.TRANSPARENT);
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(active ? ACCENT : ICON);
        item.addView(icon, new LinearLayout.LayoutParams(dp(16), dp(16)));
        TextView label = new TextView(this);
        label.setText(labelText);
        label.setTextSize(14);
        label.setTextColor(active ? ACCENT : TEXT);
        label.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -1, 1);
        labelParams.leftMargin = dp(8);
        item.addView(label, labelParams);
        TextView count = new TextView(this);
        count.setText(String.valueOf(countValue));
        count.setTextSize(12);
        count.setTextColor(MUTED);
        count.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        item.addView(count, new LinearLayout.LayoutParams(dp(40), -1));
        item.setOnClickListener(action);
        parent.addView(item, new LinearLayout.LayoutParams(-1, dp(48)));
    }

    private void addTrashRow(LinearLayout parent) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(20), 0, dp(48), 0);
        item.setBackgroundColor(searchTrash ? ACCENT_DIM : Color.TRANSPARENT);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ui_trash);
        icon.setColorFilter(searchTrash ? ACCENT : ICON);
        item.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView label = new TextView(this);
        label.setText("回收站");
        label.setTextSize(16);
        label.setTextColor(searchTrash ? ACCENT : TEXT);
        label.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -1, 1);
        labelParams.leftMargin = dp(8);
        item.addView(label, labelParams);
        TextView count = new TextView(this);
        count.setText(String.valueOf(trashCount()));
        count.setTextSize(12);
        count.setTextColor(MUTED);
        count.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        item.addView(count, new LinearLayout.LayoutParams(dp(40), -1));
        item.setOnClickListener(v -> {
            searchFavoriteOnly = false;
            searchTrash = true;
            selectedFolder = "";
            selectedTag = "";
            librarySelectMode = false;
            selectedNoteIds.clear();
            renderLibrary();
        });
        parent.addView(item, new LinearLayout.LayoutParams(-1, dp(48)));
    }

    private void addTreeRootRow(LinearLayout parent, String labelText, boolean tags) {
        boolean expanded = tags ? tagTreeExpanded : folderTreeExpanded;
        boolean active = tags ? "__tags__".equals(selectedTag) : "__folders__".equals(selectedFolder);
        boolean hasChildren = tags ? !library.tags.isEmpty() : !library.folders.isEmpty();
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(20), 0, dp(8), 0);
        item.setBackgroundColor(active ? ACCENT_DIM : Color.TRANSPARENT);
        ImageView icon = new ImageView(this);
        icon.setImageResource(tags ? R.drawable.ui_tag : R.drawable.ui_folder);
        icon.setColorFilter(active ? ACCENT : ICON);
        item.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView label = new TextView(this);
        label.setText(labelText);
        label.setTextSize(16);
        label.setTextColor(active ? ACCENT : TEXT);
        label.setGravity(Gravity.CENTER_VERTICAL);
        item.addView(label, new LinearLayout.LayoutParams(-2, -1));
        ImageView create = iconButton(R.drawable.ui_plus_circle, 28, ACCENT,
                "新建" + labelText, v -> {
                    if (tags) tagDialog("");
                    else folderDialog("");
                });
        LinearLayout.LayoutParams createParams = new LinearLayout.LayoutParams(dp(28), dp(28));
        createParams.leftMargin = dp(4);
        item.addView(create, createParams);
        Space spacer = new Space(this);
        item.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        TextView count = new TextView(this);
        count.setText(String.valueOf(tags ? tagRootNoteCount() : folderRootNoteCount()));
        count.setTextSize(12);
        count.setTextColor(MUTED);
        count.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        item.addView(count, new LinearLayout.LayoutParams(dp(38), -1));
        ImageView expand = iconButton(expanded ? R.drawable.ui_chevron_down : R.drawable.ui_chevron_right,
                40, hasChildren ? ICON_SECONDARY : Color.TRANSPARENT,
                expanded ? "收起" + labelText : "展开" + labelText, v -> {
                    if (tags) tagTreeExpanded = !tagTreeExpanded;
                    else folderTreeExpanded = !folderTreeExpanded;
                    renderLibrary();
                });
        if (!hasChildren) expand.setEnabled(false);
        item.addView(expand, new LinearLayout.LayoutParams(dp(40), dp(48)));
        item.setOnClickListener(v -> {
            searchFavoriteOnly = false;
            searchTrash = false;
            librarySelectMode = false;
            selectedNoteIds.clear();
            if (tags) {
                selectedFolder = "";
                selectedTag = "__tags__";
            } else {
                selectedFolder = "__folders__";
                selectedTag = "";
            }
            renderLibrary();
        });
        parent.addView(item, new LinearLayout.LayoutParams(-1, dp(48)));
    }

    private void addSidebarDivider(LinearLayout parent, int startMargin, int endMargin) {
        View divider = new View(this);
        divider.setBackgroundColor(DIVIDER);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.5f)));
        params.leftMargin = startMargin;
        params.rightMargin = endMargin;
        parent.addView(divider, params);
    }

    private void addTreeEntries(LinearLayout parent, List<String> paths, Set<String> expanded,
                                boolean tags, String parentPath, int depth) {
        ArrayList<String> children = new ArrayList<>();
        String prefix = parentPath.isEmpty() ? "" : parentPath + "/";
        for (String path : paths) {
            if (!path.startsWith(prefix)) continue;
            String remainder = path.substring(prefix.length());
            if (!remainder.isEmpty() && !remainder.contains("/")) children.add(path);
        }
        children.sort(String.CASE_INSENSITIVE_ORDER);
        for (String path : children) {
            addTreeEntry(parent, path, expanded, tags, depth);
            if (expanded.contains(path)) {
                addTreeEntries(parent, paths, expanded, tags, path, depth + 1);
            }
        }
    }

    private void addTreeEntry(LinearLayout parent, String path, Set<String> expanded,
                              boolean tags, int depth) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(36 + Math.max(0, depth - 1) * 16), 0, dp(8), 0);
        boolean active = tags ? selectedTag.equals(path) : selectedFolder.equals(path);
        item.setBackgroundColor(active ? ACCENT_DIM : Color.TRANSPARENT);

        boolean hasChildren = hasTreeChildren(tags ? library.tags : library.folders, path);
        ImageView treeIcon = new ImageView(this);
        treeIcon.setImageResource(tags
                ? (active ? R.drawable.ui_tag_accent : R.drawable.ui_tag_small)
                : (active ? R.drawable.ui_folder_accent : R.drawable.ui_folder_small));
        if (!active) treeIcon.setColorFilter(ICON);
        item.addView(treeIcon, new LinearLayout.LayoutParams(dp(16), dp(16)));

        TextView name = new TextView(this);
        name.setText(treeName(path));
        name.setTextSize(14);
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setTextColor(active ? ACCENT : TEXT);
        if (active) name.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0, -1, 1);
        nameParams.leftMargin = dp(8);
        nameParams.rightMargin = dp(4);
        item.addView(name, nameParams);
        int count = treePathNoteCount(path, tags);
        TextView total = new TextView(this);
        total.setText(count == 0 ? "" : String.valueOf(count));
        total.setTextSize(12);
        total.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        total.setTextColor(MUTED);
        item.addView(total, new LinearLayout.LayoutParams(dp(44), -1));
        ImageView more = iconButton(R.drawable.ui_more, 32, ICON_SECONDARY, "更多操作",
                v -> treeMenu(path, tags, v));
        item.addView(more, new LinearLayout.LayoutParams(dp(32), dp(48)));
        ImageView disclosure = iconButton(
                expanded.contains(path) ? R.drawable.ui_chevron_down : R.drawable.ui_chevron_right,
                32, hasChildren ? ICON_SECONDARY : Color.TRANSPARENT,
                hasChildren ? (expanded.contains(path) ? "收起" : "展开") + path : path, v -> {
                    if (!expanded.add(path)) expanded.remove(path);
                    renderLibrary();
                });
        if (!hasChildren) disclosure.setEnabled(false);
        item.addView(disclosure, new LinearLayout.LayoutParams(dp(32), dp(48)));
        item.setOnClickListener(v -> selectTreePath(path, tags));
        item.setOnLongClickListener(v -> {
            treeMenu(path, tags, v);
            return true;
        });
        item.setContentDescription((tags ? "标签 " : "文件夹 ") + path + "，" + count + " 本笔记");
        parent.addView(item, new LinearLayout.LayoutParams(-1, dp(48)));
    }

    private boolean hasTreeChildren(List<String> paths, String parentPath) {
        String prefix = parentPath + "/";
        for (String path : paths) {
            if (path.startsWith(prefix) && path.length() > prefix.length()
                    && !path.substring(prefix.length()).contains("/")) return true;
        }
        return false;
    }

    private int treePathNoteCount(String path, boolean tags) {
        int count = 0;
        for (Notebook note : library.notes) {
            if (note.trashed) continue;
            if (tags ? hasTagWithin(note, path) : isTreePathWithin(note.folder, path)) count++;
        }
        return count;
    }

    private int activeNoteCount() {
        int count = 0;
        for (Notebook note : library.notes) if (!note.trashed) count++;
        return count;
    }

    private int trashCount() {
        int count = 0;
        for (Notebook note : library.notes) if (note.trashed) count++;
        return count;
    }

    private int uncategorizedCount() {
        int count = 0;
        for (Notebook note : library.notes) {
            if (!note.trashed && note.folder.trim().isEmpty()) count++;
        }
        return count;
    }

    private int untaggedCount() {
        int count = 0;
        for (Notebook note : library.notes) {
            if (!note.trashed && note.tags.replace(",", "").trim().isEmpty()) count++;
        }
        return count;
    }

    private int folderRootNoteCount() {
        int count = 0;
        for (Notebook note : library.notes) {
            if (!note.trashed && !note.folder.trim().isEmpty()) count++;
        }
        return count;
    }

    private int tagRootNoteCount() {
        int count = 0;
        for (Notebook note : library.notes) {
            if (!note.trashed && !note.tags.replace(",", "").trim().isEmpty()) count++;
        }
        return count;
    }

    private void selectAllNotes() {
        searchFavoriteOnly = false;
        searchTrash = false;
        selectedFolder = "";
        selectedTag = "";
        librarySelectMode = false;
        selectedNoteIds.clear();
        renderLibrary();
    }

    private void selectSpecialFolder(String value) {
        searchFavoriteOnly = false;
        searchTrash = false;
        selectedFolder = value;
        selectedTag = "";
        librarySelectMode = false;
        selectedNoteIds.clear();
        renderLibrary();
    }

    private void selectSpecialTag(String value) {
        searchFavoriteOnly = false;
        searchTrash = false;
        selectedFolder = "";
        selectedTag = value;
        librarySelectMode = false;
        selectedNoteIds.clear();
        renderLibrary();
    }

    private boolean hasTagWithin(Notebook note, String path) {
        for (String tag : note.tags.split(",")) {
            String value = tag.trim();
            if (isTreePathWithin(value, path)) return true;
        }
        return false;
    }

    private String treeName(String path) {
        int separator = path.lastIndexOf('/');
        return separator < 0 ? path : path.substring(separator + 1);
    }

    private void selectTreePath(String path, boolean tags) {
        searchFavoriteOnly = false;
        searchTrash = false;
        librarySelectMode = false;
        selectedNoteIds.clear();
        selectedFolder = tags ? "" : path;
        selectedTag = tags ? path : "";
        renderLibrary();
    }

    private void treeMenu(String path, boolean tags, View anchor) {
        LinearLayout surface = popupSurface();
        popupHeader(surface, treeName(path));
        popupDivider(surface, 0);
        if (treePathDepth(path) < 6) {
            popupItem(surface, tags ? R.drawable.ui_create_sub_tag : R.drawable.ui_create_sub_folder,
                    tags ? "新建子级标签" : "新建子级文件夹", TEXT, ICON, 16, () -> {
                        if (tags) tagDialog(path);
                        else folderDialog(path);
                    });
            popupDivider(surface, 16);
        }
        popupItem(surface, R.drawable.ui_edit, tags ? "编辑标签" : "编辑文件夹",
                TEXT, ICON, 16, () -> renameTreePath(path, tags));
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_move, "移动至", TEXT, ICON, 16,
                () -> moveTreePath(path, tags));
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_delete, "删除", DANGER, DANGER, 16,
                () -> deleteTreePath(path, tags));
        showPopup(anchor, surface, 240, true);
    }

    private int treePathDepth(String path) {
        return path.isEmpty() ? 0 : path.split("/").length;
    }

    private String parentTreePath(String path) {
        int separator = path.lastIndexOf('/');
        return separator < 0 ? "" : path.substring(0, separator);
    }

    private String childTreePath(String parent, String name) {
        return parent.isEmpty() ? name : parent + "/" + name;
    }

    private boolean isTreePathWithin(String path, String parent) {
        return path.equals(parent) || path.startsWith(parent + "/");
    }

    private void folderDialog() {
        folderDialog("");
    }

    private void folderDialog(String parentPath) {
        EditText input = new EditText(this);
        input.setHint("文件夹名称");
        String dialogTitle = parentPath.isEmpty() ? "新建文件夹" : "新建子级文件夹";
        new AlertDialog.Builder(this).setTitle(dialogTitle).setView(input)
                .setNegativeButton("取消", null).setPositiveButton("创建", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty() || name.contains("/") || name.startsWith("__")) {
                        Toast.makeText(this, "请输入不含 / 的文件夹名称", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String path = childTreePath(parentPath, name);
                    if (library.folders.contains(path)) {
                        Toast.makeText(this, "同级文件夹已存在", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    library.folders.add(path);
                    folderTreeExpanded = true;
                    if (!parentPath.isEmpty()) expandedFolders.add(parentPath);
                    saveAsync();
                    if (libraryMode) renderLibrary();
                }).show();
    }

    private void tagDialog(String parentPath) {
        EditText input = new EditText(this);
        input.setHint("标签名称");
        String dialogTitle = parentPath.isEmpty() ? "新建标签" : "新建子级标签";
        new AlertDialog.Builder(this).setTitle(dialogTitle).setView(input)
                .setNegativeButton("取消", null).setPositiveButton("创建", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty() || name.contains(",") || name.contains("/") || name.startsWith("__")) {
                        Toast.makeText(this, "标签名称格式无效", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String path = childTreePath(parentPath, name);
                    if (path.isEmpty()) {
                        Toast.makeText(this, "标签路径不能为空", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (library.tags.contains(path)) {
                        Toast.makeText(this, "同级标签已存在", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    addTagPath(path);
                    tagTreeExpanded = true;
                    if (!parentPath.isEmpty()) expandedTags.add(parentPath);
                    String createdParent = parentTreePath(path);
                    if (!createdParent.isEmpty()) expandedTags.add(createdParent);
                    saveAsync();
                    if (libraryMode) renderLibrary();
                }).show();
    }

    private String normalizeTreePath(String path) {
        StringBuilder normalized = new StringBuilder();
        for (String part : path.split("/")) {
            String name = part.trim();
            if (name.isEmpty()) return "";
            if (normalized.length() > 0) normalized.append('/');
            normalized.append(name);
        }
        return normalized.toString();
    }

    private void addTagPath(String path) {
        StringBuilder parent = new StringBuilder();
        for (String part : path.split("/")) {
            if (parent.length() > 0) parent.append('/');
            parent.append(part);
            String value = parent.toString();
            if (!library.tags.contains(value)) library.tags.add(value);
        }
    }

    private void renameTreePath(String path, boolean tags) {
        EditText input = new EditText(this);
        input.setText(treeName(path));
        input.setSingleLine(true);
        new AlertDialog.Builder(this).setTitle(tags ? "编辑标签" : "编辑文件夹").setView(input)
                .setNegativeButton("取消", null).setPositiveButton("保存", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty() || name.contains("/") || (tags && name.contains(","))) {
                        Toast.makeText(this, "名称格式无效", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String replacement = childTreePath(parentTreePath(path), name);
                    ArrayList<String> paths = tags ? library.tags : library.folders;
                    if (!replacement.equals(path) && paths.contains(replacement)) {
                        Toast.makeText(this, "同级名称已存在", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    replaceTreePaths(paths, path, replacement);
                    replaceExpandedTreePaths(tags ? expandedTags : expandedFolders, path, replacement);
                    if (tags) {
                        rewriteNoteTags(path, replacement, false);
                    } else {
                        for (Notebook note : library.notes) {
                            if (isTreePathWithin(note.folder, path)) {
                                note.folder = replacement + note.folder.substring(path.length());
                            }
                        }
                    }
                    updateSelectedTreePath(path, replacement, tags);
                    saveAsync();
                    if (libraryMode) renderLibrary();
                }).show();
    }

    private void moveTreePath(String path, boolean tags) {
        ArrayList<String> paths = tags ? library.tags : library.folders;
        ArrayList<String> destinations = new ArrayList<>();
        destinations.add("");
        int subtreeDepth = treeSubtreeDepth(paths, path);
        for (String candidate : paths) {
            if (candidate.equals(path) || isTreePathWithin(candidate, path)) continue;
            if (treePathDepth(candidate) + 1 + subtreeDepth > 6) continue;
            if (!destinations.contains(candidate)) destinations.add(candidate);
        }
        String[] labels = new String[destinations.size()];
        for (int i = 0; i < destinations.size(); i++) {
            labels[i] = destinations.get(i).isEmpty() ? "根目录" : destinations.get(i);
        }
        new AlertDialog.Builder(this).setTitle("移动至")
                .setItems(labels, (dialog, which) -> {
                    String replacement = childTreePath(destinations.get(which), treeName(path));
                    if (replacement.equals(path)) return;
                    if (paths.contains(replacement)) {
                        Toast.makeText(this, "目标位置已存在同名项目", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    replaceTreePaths(paths, path, replacement);
                    replaceExpandedTreePaths(tags ? expandedTags : expandedFolders, path, replacement);
                    if (tags) {
                        rewriteNoteTags(path, replacement, false);
                    } else {
                        for (Notebook note : library.notes) {
                            if (isTreePathWithin(note.folder, path)) {
                                note.folder = replacement + note.folder.substring(path.length());
                            }
                        }
                    }
                    updateSelectedTreePath(path, replacement, tags);
                    String newParent = parentTreePath(replacement);
                    if (!newParent.isEmpty()) (tags ? expandedTags : expandedFolders).add(newParent);
                    saveAsync();
                    if (libraryMode) renderLibrary();
                }).show();
    }

    private void deleteTreePath(String path, boolean tags) {
        String title = tags ? "删除标签" : "删除文件夹";
        String message = tags
                ? "删除“" + path + "”及其子标签，并从笔记中移除这些标签？"
                : "删除“" + path + "”及其子文件夹，相关笔记将移到回收站？";
        new AlertDialog.Builder(this).setTitle(title).setMessage(message)
                .setNegativeButton("取消", null).setPositiveButton("删除", (d, w) -> {
                    ArrayList<String> paths = tags ? library.tags : library.folders;
                    paths.removeIf(value -> isTreePathWithin(value, path));
                    if (tags) {
                        rewriteNoteTags(path, "", true);
                    } else {
                        long now = System.currentTimeMillis();
                        for (Notebook note : library.notes) {
                            if (isTreePathWithin(note.folder, path)) {
                                note.trashed = true;
                                note.folder = "";
                                note.modified = now;
                            }
                        }
                    }
                    updateSelectedTreePath(path, "", tags);
                    (tags ? expandedTags : expandedFolders).removeIf(value -> isTreePathWithin(value, path));
                    saveAsync();
                    if (libraryMode) renderLibrary();
                }).show();
    }

    private void replaceTreePaths(ArrayList<String> paths, String oldPath, String replacement) {
        ArrayList<String> updated = new ArrayList<>();
        for (String path : paths) {
            String value = isTreePathWithin(path, oldPath)
                    ? replacement + path.substring(oldPath.length()) : path;
            if (!updated.contains(value)) updated.add(value);
        }
        paths.clear();
        paths.addAll(updated);
    }

    private int treeSubtreeDepth(List<String> paths, String path) {
        int depth = 0;
        int parentDepth = treePathDepth(path);
        for (String value : paths) {
            if (isTreePathWithin(value, path)) {
                depth = Math.max(depth, treePathDepth(value) - parentDepth);
            }
        }
        return depth;
    }

    private void replaceExpandedTreePaths(Set<String> expanded, String oldPath, String replacement) {
        ArrayList<String> updated = new ArrayList<>();
        for (String value : expanded) {
            String path = isTreePathWithin(value, oldPath)
                    ? replacement + value.substring(oldPath.length()) : value;
            if (!updated.contains(path)) updated.add(path);
        }
        expanded.clear();
        expanded.addAll(updated);
    }

    private void rewriteNoteTags(String oldPath, String replacement, boolean remove) {
        for (Notebook note : library.notes) {
            ArrayList<String> updated = new ArrayList<>();
            for (String value : note.tags.split(",")) {
                String tag = value.trim();
                if (isTreePathWithin(tag, oldPath)) {
                    if (!remove) updated.add(replacement + tag.substring(oldPath.length()));
                } else if (!tag.isEmpty()) {
                    updated.add(tag);
                }
            }
            note.tags = String.join(",", updated);
        }
    }

    private void updateSelectedTreePath(String oldPath, String replacement, boolean tags) {
        String selected = tags ? selectedTag : selectedFolder;
        if (!isTreePathWithin(selected, oldPath)) return;
        String updated = replacement.isEmpty() ? ""
                : replacement + selected.substring(oldPath.length());
        if (tags) selectedTag = updated;
        else selectedFolder = updated;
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
            if (searchFavoriteOnly && !note.favorite) continue;
            if ("pdf".equals(libraryKindFilter) && !"pdf".equals(note.kind)) continue;
            if ("note".equals(libraryKindFilter) && "pdf".equals(note.kind)) continue;
            if ("__uncategorized__".equals(selectedFolder) && !note.folder.trim().isEmpty()) continue;
            if ("__folders__".equals(selectedFolder) && note.folder.trim().isEmpty()) continue;
            if (!selectedFolder.isEmpty() && !"__uncategorized__".equals(selectedFolder)
                    && !"__folders__".equals(selectedFolder)
                    && !isTreePathWithin(note.folder, selectedFolder)) continue;
            if ("__untagged__".equals(selectedTag) && !note.tags.replace(",", "").trim().isEmpty()) continue;
            if ("__tags__".equals(selectedTag) && note.tags.replace(",", "").trim().isEmpty()) continue;
            if (!selectedTag.isEmpty() && !"__untagged__".equals(selectedTag)
                    && !"__tags__".equals(selectedTag) && !hasTagWithin(note, selectedTag)) continue;
            String query = search.toLowerCase(Locale.ROOT);
            if (!query.isEmpty() && !note.title.toLowerCase(Locale.ROOT).contains(query)
                    && !note.folder.toLowerCase(Locale.ROOT).contains(query)
                    && !note.tags.toLowerCase(Locale.ROOT).contains(query)) continue;
            result.add(note);
        }
        Comparator<Notebook> order = switch (normalizedSort()) {
            case "title_asc" -> Comparator.comparing(n -> n.title.toLowerCase(Locale.ROOT));
            case "title_desc" -> Comparator.comparing((Notebook n) -> n.title.toLowerCase(Locale.ROOT)).reversed();
            case "modified_asc" -> Comparator.comparingLong((Notebook n) -> n.modified);
            case "created_desc" -> Comparator.comparingLong((Notebook n) -> n.created).reversed();
            case "created_asc" -> Comparator.comparingLong((Notebook n) -> n.created);
            case "manual" -> null;
            default -> Comparator.comparingLong((Notebook n) -> n.modified).reversed();
        };
        if (order != null) result.sort(order);
        return result;
    }

    private boolean hasTag(Notebook note, String selected) {
        for (String tag : note.tags.split(",")) {
            if (isTreePathWithin(tag.trim(), selected)) return true;
        }
        return false;
    }

    private View noteCard(Notebook note) {
        LinearLayout card = column();
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(0, 0, 0, dp(5));
        if (librarySelectMode && selectedNoteIds.contains(note.id)) {
            card.setBackground(rounded(ACCENT_DIM, 12, 0));
        }
        card.setOnClickListener(v -> {
            if (librarySelectMode) toggleNoteSelection(note);
            else openNote(note);
        });
        FrameLayout holder = new FrameLayout(this);
        Notebook.Page first = note.pages.get(0);
        boolean pageLandscape = first.width > first.height;
        int previewWidth = pageLandscape ? 146 : 130;
        int previewHeight = pageLandscape ? 118 : 162;
        PageThumbnail preview = new PageThumbnail(first, -1, false);
        int previewContext = "note".equals(note.kind) ? note.cover : Color.WHITE;
        preview.setBackground(rounded(previewContext, 4, DIVIDER));
        preview.setClipToOutline(true);
        preview.setElevation(dp(3));
        FrameLayout.LayoutParams previewParams = new FrameLayout.LayoutParams(
                dp(previewWidth), dp(previewHeight), Gravity.CENTER_HORIZONTAL);
        previewParams.topMargin = dp(pageLandscape ? 56 : 12);
        holder.addView(preview, previewParams);
        if (librarySelectMode) {
            TextView badge = selectionBadge(selectedNoteIds.contains(note.id));
            FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(
                    dp(24), dp(24), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            badgeParams.bottomMargin = dp(12);
            holder.addView(badge, badgeParams);
        }
        preview.setOnClickListener(v -> {
            if (librarySelectMode) toggleNoteSelection(note);
            else openNote(note);
        });
        card.addView(holder, new LinearLayout.LayoutParams(-1, dp(190)));
        TextView name = new TextView(this);
        name.setText(note.title);
        name.setTextSize(14);
        name.setTextColor(TEXT);
        name.setMaxLines(2);
        name.setMinHeight(dp(20));
        name.setGravity(Gravity.CENTER_HORIZONTAL);
        name.setCompoundDrawablesWithIntrinsicBounds(0, 0, R.drawable.ui_chevron_down_small, 0);
        name.setCompoundDrawableTintList(ColorStateList.valueOf(ICON_SECONDARY));
        name.setCompoundDrawablePadding(dp(4));
        name.setPadding(dp(4), 0, dp(4), 0);
        name.setOnClickListener(v -> {
            if (librarySelectMode) toggleNoteSelection(note);
            else noteMenu(note, v);
        });
        name.setOnLongClickListener(v -> {
            noteMenu(note, v);
            return true;
        });
        card.addView(name, new LinearLayout.LayoutParams(-1, dp(42)));
        TextView meta = new TextView(this);
        meta.setText(formatNoteDate(note.modified));
        meta.setTextSize(10);
        meta.setTextColor(MUTED);
        meta.setGravity(Gravity.CENTER_HORIZONTAL);
        card.addView(meta, new LinearLayout.LayoutParams(-1, dp(18)));
        TextView tags = new TextView(this);
        tags.setText(note.tags.isEmpty() ? "" : "#" + note.tags.replace(",", "  #"));
        tags.setTextSize(10);
        tags.setTextColor(ACCENT);
        tags.setGravity(Gravity.CENTER);
        tags.setSingleLine(true);
        tags.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(tags, new LinearLayout.LayoutParams(-1, dp(20)));
        android.widget.GridLayout.LayoutParams params = new android.widget.GridLayout.LayoutParams();
        params.width = 0;
        params.height = dp(280);
        params.columnSpec = android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f);
        card.setLayoutParams(params);
        return card;
    }

    private String formatNoteDate(long time) {
        if (time <= 0) time = System.currentTimeMillis();
        return new java.text.SimpleDateFormat("yyyy/MM/dd", Locale.getDefault()).format(new Date(time));
    }

    private void toggleNoteSelection(Notebook note) {
        if (!selectedNoteIds.add(note.id)) selectedNoteIds.remove(note.id);
        renderLibrary();
    }

    private void openNote(Notebook note) {
        current = note;
        currentPage = Math.max(0, Math.min(current.openedPage, current.pages.size() - 1));
        openNoteIds.remove(note.id);
        openNoteIds.add(0, note.id);
        while (openNoteIds.size() > 8) openNoteIds.remove(openNoteIds.size() - 1);
        libraryMode = false;
        showEditor();
    }

    private void showEditor() {
        base(true);
        title = new TextView(this);
        status = new TextView(this);
        editorPanelView = null;
        primaryCanvasTitle = null;
        secondaryCanvasTitle = null;
        board = new Board(this, this, (asset, page) -> {
            try { return media.bitmap(asset, page); } catch (IOException error) { return null; }
        });
        activeBoard = board;
        board.setBackgroundColor(PAPER_AREA);
        board.setCanvasColor(PAPER_AREA);
        body.addView(editorTabs(), new LinearLayout.LayoutParams(-1, dp(36)));
        body.addView(editorFunctionBar(), new LinearLayout.LayoutParams(-1, dp(48)));
        body.addView(editorTools(), new LinearLayout.LayoutParams(-1, dp(48)));
        loadPage();
        editorWorkspace = row();
        editorWorkspace.setBackgroundColor(PAPER_AREA);
        if (!editorPanel.isEmpty() && !editorPanel.equals("layers")) {
            editorPanelView = editorSidebar();
            editorWorkspace.addView(editorPanelView,
                    new LinearLayout.LayoutParams(editorPanelWidth(), -1));
        }
        if (splitEditor && current.pages.size() > 1) {
            secondaryPage = Math.max(0, Math.min(secondaryPage, current.pages.size() - 1));
            if (secondaryPage == currentPage) secondaryPage = (currentPage + 1) % current.pages.size();
            LinearLayout primary = editorCanvas("画布 1", board, currentPage);
            editorWorkspace.addView(primary, new LinearLayout.LayoutParams(0, -1, 1));
            secondaryBoard = new Board(this, this, (asset, page) -> {
                try { return media.bitmap(asset, page); } catch (IOException error) { return null; }
            });
            secondaryBoard.setBackgroundColor(PAPER_AREA);
            secondaryBoard.setCanvasColor(PAPER_AREA);
            secondaryBoard.setPage(current.pages.get(secondaryPage));
            if (!selectedTool.equals("text") && !selectedTool.equals("image")) {
                secondaryBoard.setTool(selectedTool);
            }
            secondaryBoard.ink = ink;
            secondaryBoard.width = selectedTool.equals("erase") || selectedTool.equals("partial")
                    ? eraserWidth : stroke;
            secondaryBoard.shape = shape;
            secondaryBoard.penOnly = penOnly;
            secondaryBoard.locked = current.locked;
            LinearLayout secondary = editorCanvas("画布 2", secondaryBoard, secondaryPage);
            editorWorkspace.addView(secondary, new LinearLayout.LayoutParams(0, -1, 1));
        } else {
            splitEditor = false;
            secondaryBoard = null;
            editorWorkspace.addView(board, new LinearLayout.LayoutParams(0, -1, 1));
        }
        if (!editorPanel.isEmpty() && editorPanel.equals("layers")) {
            editorPanelView = editorSidebar();
            editorWorkspace.addView(editorPanelView,
                    new LinearLayout.LayoutParams(editorPanelWidth(), -1));
        }
        body.addView(editorWorkspace, new LinearLayout.LayoutParams(-1, 0, 1));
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
            int index = editorPanel.equals("layers") ? editorWorkspace.getChildCount() : 0;
            editorWorkspace.addView(editorPanelView, index,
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
        ImageView closePanel = iconButton(R.drawable.ui_close, 40, ICON, "关闭面板", v -> {
            editorPanel = "";
            updateEditorPanelLayout();
        });
        heading.addView(closePanel, new LinearLayout.LayoutParams(dp(40), dp(40)));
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
        ImageView closePanel = iconButton(R.drawable.ui_close, 40, ICON, "关闭面板", v -> {
            editorPanel = "";
            updateEditorPanelLayout();
        });
        heading.addView(closePanel, new LinearLayout.LayoutParams(dp(40), dp(40)));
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
            ImageView layerMore = iconButton(R.drawable.ui_more, 36, ICON_SECONDARY, "图层操作",
                    v -> layerMenu(layer, v));
            item.addView(layerMore, new LinearLayout.LayoutParams(dp(36), dp(36)));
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
        LinearLayout surface = popupSurface();
        popupHeader(surface, layer.name);
        popupDivider(surface, 0);
        popupItem(surface, R.drawable.ui_edit, "重命名图层", TEXT, ICON, 16, () -> {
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
        });
        if (current.pages.get(currentPage).layers.size() > 1) {
            popupDivider(surface, 16);
            popupItem(surface, R.drawable.ui_delete, "删除图层", DANGER, DANGER, 16, () -> {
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
            });
        }
        showPopup(anchor, surface, 240, true);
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
            ImageView pageMore = iconButton(R.drawable.ui_more, 36, ICON_SECONDARY, "页面操作",
                    v -> editorPageMenu(index, v));
            item.addView(pageMore, new LinearLayout.LayoutParams(dp(36), dp(36)));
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
        updateEditorPanelItems();
    }

    private void editorPageMenu(int pageIndex, View anchor) {
        Notebook.Page page = current.pages.get(pageIndex);
        LinearLayout surface = popupSurface();
        popupItem(surface, R.drawable.ui_check_circle, page.bookmarked ? "移除书签" : "添加书签",
                TEXT, ICON, 16, () -> {
            page.bookmarked = !page.bookmarked;
            saveAsync();
            updateEditorPanelItems();
        });
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_edit, "重命名页面", TEXT, ICON, 16, () -> {
            EditText input = new EditText(this);
            input.setText(page.title);
            new AlertDialog.Builder(this).setTitle("页面标题").setView(input)
                    .setNegativeButton("取消", null).setPositiveButton("保存", (dialog, which) -> {
                        page.title = input.getText().toString().trim();
                        saveAsync();
                        updateEditorPanelItems();
                    }).show();
        });
        if (current.pages.size() > 1) {
            popupDivider(surface, 16);
            popupItem(surface, R.drawable.ui_delete, "删除页面", DANGER, DANGER, 16, () -> {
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
        });
        }
        showPopup(anchor, surface, 240, true);
    }

    private View editorTabs() {
        LinearLayout wrapper = row();
        wrapper.setGravity(Gravity.CENTER_VERTICAL);
        wrapper.setBackgroundColor(PANEL_RAISED);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = row();
        tabs.setBackgroundColor(PANEL_RAISED);
        if (current != null && !openNoteIds.contains(current.id)) openNoteIds.add(0, current.id);
        ArrayList<Notebook> visibleTabs = new ArrayList<>();
        for (String id : openNoteIds) {
            for (Notebook note : library.notes) {
                if (note.id.equals(id) && !note.trashed) {
                    visibleTabs.add(note);
                    break;
                }
            }
        }
        if (visibleTabs.isEmpty() && current != null) visibleTabs.add(current);
        for (Notebook note : visibleTabs) {
            boolean active = note == current;
            FrameLayout tab = new FrameLayout(this);
            GradientDrawable tabBg = new GradientDrawable();
            tabBg.setColor(active ? PANEL : Color.TRANSPARENT);
            tabBg.setCornerRadii(new float[]{dp(8), dp(8), dp(8), dp(8), 0, 0, 0, 0});
            tab.setBackground(tabBg);
            TextView label = new TextView(this);
            label.setText(note.title);
            label.setTextSize(13);
            label.setTextColor(active ? TEXT : MUTED);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            label.setGravity(Gravity.CENTER_VERTICAL);
            label.setPadding(dp(12), 0, dp(28), 0);
            label.setOnClickListener(v -> {
                if (note != current) openNote(note);
            });
            tab.addView(label, new FrameLayout.LayoutParams(-1, dp(32), Gravity.BOTTOM));
            ImageView close = new ImageView(this);
            close.setImageResource(R.drawable.ui_close);
            close.setColorFilter(active ? ICON : ICON_SECONDARY);
            close.setPadding(dp(2), dp(2), dp(2), dp(2));
            close.setContentDescription("关闭 " + note.title);
            close.setOnClickListener(v -> {
                openNoteIds.remove(note.id);
                if (note == current) {
                    if (openNoteIds.isEmpty()) showLibrary();
                    else openTabById(openNoteIds.get(0));
                } else {
                    showEditor();
                }
            });
            FrameLayout.LayoutParams closeParams = new FrameLayout.LayoutParams(
                    dp(16), dp(16), Gravity.END | Gravity.CENTER_VERTICAL);
            closeParams.rightMargin = dp(9);
            tab.addView(close, closeParams);
            tabs.addView(tab, new LinearLayout.LayoutParams(dp(134), dp(32)));
        }
        scroll.addView(tabs);
        wrapper.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1));
        TextView count = new TextView(this);
        count.setText(visibleTabs.size() + "  ⌄");
        count.setTextSize(12);
        count.setTextColor(TEXT);
        count.setGravity(Gravity.CENTER);
        count.setBackground(rounded(PANEL, 8, DIVIDER));
        count.setOnClickListener(this::tabManagerMenu);
        LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(dp(46), dp(28));
        countParams.rightMargin = dp(8);
        countParams.leftMargin = dp(4);
        wrapper.addView(count, countParams);
        return wrapper;
    }

    private void openTabById(String id) {
        for (Notebook note : library.notes) {
            if (note.id.equals(id) && !note.trashed) {
                openNote(note);
                return;
            }
        }
        showLibrary();
    }

    private void tabManagerMenu(View anchor) {
        LinearLayout surface = popupSurface();
        popupItem(surface, R.drawable.ui_close, "关闭其他标签页", TEXT, ICON, 14, () -> {
            openNoteIds.clear();
            if (current != null) openNoteIds.add(current.id);
            showEditor();
        });
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_delete, "关闭当前标签页", DANGER, DANGER, 14, () -> {
            if (current != null) openNoteIds.remove(current.id);
            if (openNoteIds.isEmpty()) showLibrary();
            else openTabById(openNoteIds.get(0));
        });
        showPopup(anchor, surface, 240, true);
    }

    private View editorFunctionBar() {
        LinearLayout bar = row();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(4), 0, dp(8), 0);
        bar.setBackgroundColor(PANEL);
        ImageView back = iconButton(R.drawable.ui_back, 40, ICON, "返回笔记库", v -> showLibrary());
        bar.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));
        ImageView save = iconButton(R.drawable.ui_cloud, 40, ICON, "保存", v -> {
            saveAsync();
            Toast.makeText(this, "已保存到本机", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams leftParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        leftParams.leftMargin = dp(4);
        bar.addView(save, leftParams);
        addToolbarIcon(bar, R.drawable.ui_camera, 40, "拍照或插入图片", v -> pickImage());
        addToolbarIcon(bar, R.drawable.ui_screen_shot, 40, "导出当前页", v -> export("png", false, currentPage));
        addToolbarIcon(bar, R.drawable.ui_mic, 40, "录音", v -> startRecording());
        Space spacer = new Space(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        ImageView touchMode = iconButton(penOnly ? R.drawable.ui_stylus : R.drawable.ui_finger,
                40, penOnly ? ACCENT : ICON, "切换书写模式", v -> {
                    penOnly = !penOnly;
                    if (board != null) board.penOnly = penOnly;
                    if (secondaryBoard != null) secondaryBoard.penOnly = penOnly;
                    showEditor();
                    Toast.makeText(this, penOnly ? "仅手写笔书写" : "手指和手写笔均可书写",
                            Toast.LENGTH_SHORT).show();
                });
        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        rightParams.leftMargin = dp(6);
        bar.addView(touchMode, rightParams);
        addRightToolbarIcon(bar, R.drawable.ui_reading_mode, "阅读/平移模式",
                selectedTool.equals("hand") ? ACCENT : ICON, v -> {
                    selectedTool = selectedTool.equals("hand") ? "fountain" : "hand";
                    activateDrawingTool(selectedTool);
                    status.setText(toolLabel(selectedTool));
                    refreshTools();
                });
        addRightToolbarIcon(bar, R.drawable.ui_library, "页面目录",
                editorPanel.equals("pages") ? ACCENT : ICON, v -> pageSidebar());
        addRightToolbarIcon(bar, R.drawable.ui_layer, "图层",
                editorPanel.equals("layers") ? ACCENT : ICON, v -> {
                    editorPanel = editorPanel.equals("layers") ? "" : "layers";
                    updateEditorPanelLayout();
                });
        addRightToolbarIcon(bar, R.drawable.ui_add_page, "添加页面", ICON, v -> addPage());
        addRightToolbarIcon(bar, R.drawable.ui_slide_bar, "双画布",
                splitEditor ? ACCENT : ICON, v -> toggleSplitEditor());
        addRightToolbarIcon(bar, R.drawable.ui_settings, "页面和纸张", ICON, v -> pageSettings());
        addRightToolbarIcon(bar, R.drawable.ui_more, "更多", ICON, this::editorMenu);
        return bar;
    }

    private void addToolbarIcon(LinearLayout parent, int iconRes, int sizeDp, String description,
                                View.OnClickListener listener) {
        ImageView view = iconButton(iconRes, sizeDp, ICON, description, listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp));
        params.leftMargin = dp(2);
        parent.addView(view, params);
    }

    private void addRightToolbarIcon(LinearLayout parent, int iconRes, String description,
                                     int tint, View.OnClickListener listener) {
        ImageView view = iconButton(iconRes, 40, tint, description, listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(40), dp(40));
        params.leftMargin = dp(4);
        parent.addView(view, params);
    }

    private void toggleSplitEditor() {
        if (current == null) return;
        if (current.pages.size() < 2 && !splitEditor) {
            Toast.makeText(this, "请先添加第二页", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!splitEditor && !isWideWindow()) {
            Toast.makeText(this, "请扩大窗口后开启双画布", Toast.LENGTH_SHORT).show();
            return;
        }
        splitEditor = !splitEditor;
        secondaryPage = splitEditor ? (currentPage + 1) % current.pages.size() : currentPage;
        showEditor();
    }

    private View editorTools() {
        toolRow = row();
        toolRow.setPadding(dp(8), 0, dp(8), 0);
        toolRow.setBackgroundColor(PANEL);
        toolRow.setGravity(Gravity.CENTER_VERTICAL);
        addTool(toolRow, R.drawable.ui_undo, "undo", "撤销");
        addTool(toolRow, R.drawable.ui_redo, "redo", "重做");
        addVerticalDivider(toolRow);
        addTool(toolRow, R.drawable.ui_tool_fountain, "fountain", "钢笔");
        addTool(toolRow, R.drawable.ui_tool_pen, "pen", "圆珠笔");
        addTool(toolRow, R.drawable.ui_tool_calligraphy, "calligraphy", "书法笔");
        addTool(toolRow, R.drawable.ui_tool_marker, "marker", "荧光笔");
        addTool(toolRow, R.drawable.ui_tool_pen, "pencil", "铅笔");
        addTool(toolRow, R.drawable.ui_tool_fountain, "brush", "软笔");
        addTool(toolRow, R.drawable.ui_tool_marker, "laser", "激光笔");
        addTool(toolRow, R.drawable.ui_tool_eraser, "erase", "橡皮擦");
        addTool(toolRow, R.drawable.ui_tool_lasso, "select", "套索");
        addTool(toolRow, R.drawable.ui_tool_shape, "shape", "图形");
        addTool(toolRow, R.drawable.ui_tool_text, "text", "文字");
        addTool(toolRow, R.drawable.ui_tool_image, "image", "图片");
        addTool(toolRow, R.drawable.ui_tool_table, "tape", "胶带");
        addTool(toolRow, R.drawable.ui_tool_hand, "hand", "移动");
        addVerticalDivider(toolRow);
        int[] colors = {0xff202630, 0xff187ca6, 0xffd64545, 0xff2e8b57, 0xff7655a5, 0xffd6a100};
        for (int color : colors) addColorDot(toolRow, color);
        addVerticalDivider(toolRow);
        addSizeDot(toolRow, 0, 2f);
        addSizeDot(toolRow, 1, 4.5f);
        addSizeDot(toolRow, 2, 8f);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setBackgroundColor(PANEL);
        scroll.addView(toolRow);
        return scroll;
    }

    private void addVerticalDivider(LinearLayout parent) {
        View divider = new View(this);
        divider.setBackgroundColor(DIVIDER);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(Math.max(1, dp(0.5f)), dp(24));
        params.leftMargin = dp(6);
        params.rightMargin = dp(6);
        parent.addView(divider, params);
    }

    private void addTool(LinearLayout row, int iconRes, String tool, String description) {
        ImageView button = iconButton(iconRes, 40, ICON, description, v -> {
            if (tool.equals("undo")) {
                if (activeBoard != null) activeBoard.undo();
                saveAsync();
                return;
            }
            if (tool.equals("redo")) {
                if (activeBoard != null) activeBoard.redo();
                saveAsync();
                return;
            }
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
        });
        button.setTag(tool);
        row.addView(button, new LinearLayout.LayoutParams(dp(40), dp(40)));
    }

    private void addColorDot(LinearLayout row, int color) {
        FrameLayout holder = new FrameLayout(this);
        View dot = new View(this);
        dot.setBackground(oval(color));
        holder.addView(dot, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        holder.setTag("color:" + color);
        holder.setOnClickListener(v -> {
            ink = color;
            if (board != null) board.ink = ink;
            if (secondaryBoard != null) secondaryBoard.ink = ink;
            refreshTools();
        });
        row.addView(holder, new LinearLayout.LayoutParams(dp(38), dp(40)));
    }

    private void addSizeDot(LinearLayout row, int level, float value) {
        FrameLayout holder = new FrameLayout(this);
        TextView dot = new TextView(this);
        dot.setText("●");
        dot.setTextSize(9 + level * 4);
        dot.setTextColor(ICON);
        dot.setGravity(Gravity.CENTER);
        holder.addView(dot, new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER));
        holder.setTag("size:" + level);
        holder.setOnClickListener(v -> {
            stroke = value;
            if (board != null && !selectedTool.equals("erase") && !selectedTool.equals("partial")) {
                board.width = stroke;
            }
            if (secondaryBoard != null && !selectedTool.equals("erase") && !selectedTool.equals("partial")) {
                secondaryBoard.width = stroke;
            }
            refreshTools();
        });
        row.addView(holder, new LinearLayout.LayoutParams(dp(38), dp(40)));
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
            Object tag = child.getTag();
            if (tag == null) continue;
            String value = tag.toString();
            if (value.startsWith("color:")) {
                boolean selected;
                try {
                    selected = ink == Integer.parseInt(value.substring(6));
                } catch (NumberFormatException error) {
                    selected = false;
                }
                GradientDrawable bg = oval(selected ? ACCENT_DIM : Color.TRANSPARENT);
                if (selected) bg.setStroke(dp(1.5f), ACCENT);
                child.setBackground(bg);
                continue;
            }
            if (value.startsWith("size:")) {
                int selectedLevel = stroke <= 3f ? 0 : stroke <= 6f ? 1 : 2;
                boolean selected = value.equals("size:" + selectedLevel);
                GradientDrawable bg = oval(selected ? ACCENT_DIM : Color.TRANSPARENT);
                if (selected) bg.setStroke(dp(1.5f), ACCENT);
                child.setBackground(bg);
                continue;
            }
            boolean selected = value.equals(selectedTool)
                    || value.equals("erase") && selectedTool.equals("partial")
                    || value.equals("select") && selectedTool.equals("selectRect");
            child.setBackground(selected ? rounded(ACCENT_DIM, 9, 0) : ripple(null, 0x14625aff));
            if (child instanceof ImageView image) {
                image.setColorFilter(selected ? ACCENT : ICON);
            }
        }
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
        board.locked = current.locked;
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

    private GradientDrawable rounded(int fill, float radiusDp, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) drawable.setStroke(Math.max(1, dp(0.5f)), strokeColor);
        return drawable;
    }

    private GradientDrawable oval(int fill) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(fill);
        return drawable;
    }

    private Drawable ripple(Drawable content, int color) {
        return new RippleDrawable(ColorStateList.valueOf(color), content, null);
    }

    private ImageView iconButton(int iconRes, int sizeDp, int tint, String description,
                                 View.OnClickListener listener) {
        ImageView view = new ImageView(this);
        view.setImageResource(iconRes);
        view.setColorFilter(tint);
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int padding = Math.max(dp(5), Math.round(sizeDp * 0.2f * getResources().getDisplayMetrics().density));
        view.setPadding(padding, padding, padding, padding);
        view.setBackground(ripple(null, 0x22625aff));
        view.setClickable(true);
        if (listener != null) view.setOnClickListener(listener);
        view.setContentDescription(description);
        return view;
    }

    private ImageView addImageButton(LinearLayout parent, int iconRes, int sizeDp, int tint,
                                     String description, View.OnClickListener listener) {
        ImageView view = iconButton(iconRes, sizeDp, tint, description, listener);
        parent.addView(view, new LinearLayout.LayoutParams(dp(sizeDp), -1));
        return view;
    }

    private TextView compoundButton(int iconRes, String label, int textColor, int iconColor,
                                    int textSize, View.OnClickListener listener) {
        return compoundButton(iconRes, label, textColor, iconColor, textSize, listener, 0);
    }

    private TextView compoundButton(int iconRes, String label, int textColor, int iconColor,
                                    int textSize, View.OnClickListener listener, int widthDp) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(textSize);
        view.setTextColor(textColor);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setSingleLine(true);
        view.setPadding(dp(8), 0, dp(8), 0);
        if (iconRes != 0) {
            Drawable icon = getDrawable(iconRes).mutate();
            icon.setBounds(0, 0, dp(20), dp(20));
            icon.setTint(iconColor);
            view.setCompoundDrawables(icon, null, null, null);
            view.setCompoundDrawablePadding(dp(6));
        }
        view.setBackground(ripple(null, 0x22625aff));
        if (listener != null) view.setOnClickListener(listener);
        if (widthDp > 0) view.setLayoutParams(new LinearLayout.LayoutParams(dp(widthDp), -1));
        return view;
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
        LinearLayout surface = popupSurface();
        if (note.trashed) {
            popupItem(surface, R.drawable.ui_check_circle, "恢复笔记", TEXT, ICON, 16, () -> {
                note.trashed = false;
                note.modified = System.currentTimeMillis();
                saveAsync();
                renderLibrary();
            });
            popupDivider(surface, 16);
            popupItem(surface, R.drawable.ui_delete, "彻底删除", DANGER, DANGER, 16,
                    () -> confirmPermanentDelete(note));
            showPopup(anchor, surface, 240, true);
            return;
        }
        popupItem(surface, R.drawable.ui_edit, "编辑", TEXT, ICON, 16, () -> {
            current = note;
            renameNote();
        });
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_copy, "复制", TEXT, ICON, 16,
                () -> copyNotes(java.util.Collections.singletonList(note)));
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_cover, "更换封面", TEXT, ICON, 16, () -> chooseCover(note));
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_export, "导出并分享", TEXT, ICON, 16, () -> {
            current = note;
            currentPage = Math.max(0, Math.min(note.openedPage, note.pages.size() - 1));
            exportDialog();
        });
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_tag, "编辑笔记标签", TEXT, ICON, 16,
                () -> metadataDialog(note));
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_move, "移动至", TEXT, ICON, 16, () -> {
            ArrayList<Notebook> one = new ArrayList<>();
            one.add(note);
            showMoveNotesDialog(one);
        });
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_star, note.favorite ? "取消收藏" : "收藏", TEXT, ICON, 16, () -> {
            note.favorite = !note.favorite;
            saveAsync();
            renderLibrary();
        });
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_lock, note.locked ? "解锁笔记" : "锁定笔记", TEXT, ICON, 16, () -> {
            note.locked = !note.locked;
            if (current == note) {
                if (board != null) board.locked = note.locked;
                if (secondaryBoard != null) secondaryBoard.locked = note.locked;
            }
            saveAsync();
            renderLibrary();
        });
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_delete, "移到回收站", DANGER, DANGER, 16, () -> {
            note.trashed = true;
            note.modified = System.currentTimeMillis();
            saveAsync();
            renderLibrary();
        });
        showPopup(anchor, surface, 240, true);
    }

    private void copyNotes(java.util.List<Notebook> notes) {
        for (Notebook note : notes) {
            Notebook copy = note.duplicate();
            int index = library.notes.indexOf(note);
            library.notes.add(Math.min(library.notes.size(), index + 1), copy);
        }
        saveAsync();
        Toast.makeText(this, "已复制", Toast.LENGTH_SHORT).show();
        if (libraryMode) renderLibrary();
    }

    private void chooseCover(Notebook note) {
        String[] names = {"海蓝", "青绿", "暮粉", "星紫", "琥珀", "石墨"};
        new AlertDialog.Builder(this).setTitle("更换封面")
                .setItems(names, (dialog, which) -> {
                    note.cover = Notebook.COVERS[Math.max(0, Math.min(which, Notebook.COVERS.length - 1))];
                    note.modified = System.currentTimeMillis();
                    saveAsync();
                    renderLibrary();
                }).show();
    }

    private void confirmPermanentDelete(Notebook note) {
        new AlertDialog.Builder(this).setTitle("彻底删除")
                .setMessage("彻底删除“" + note.title + "”？此操作不可恢复。")
                .setNegativeButton("取消", null)
                .setPositiveButton("彻底删除", (dialog, which) -> {
                    library.notes.remove(note);
                    saveAsync();
                    renderLibrary();
                }).show();
    }

    private void librarySidebar() {
        ArrayList<String> items = new ArrayList<>();
        items.add("全部笔记");
        items.add("收藏");
        items.add("未分类");
        items.add("未标签");
        items.add("回收站");
        for (String folder : library.folders) items.add("文件夹 · " + folder);
        for (String tag : library.tags) items.add("标签 · " + tag);
        items.add("新建文件夹");
        items.add("新建标签");
        items.add("设置");
        new AlertDialog.Builder(this).setTitle("笔记库")
                .setItems(items.toArray(new String[0]), (dialog, which) -> {
                    int folderStart = 5;
                    int tagStart = folderStart + library.folders.size();
                    int createFolderIndex = tagStart + library.tags.size();
                    int createTagIndex = createFolderIndex + 1;
                    if (which == 0) {
                        selectAllNotes();
                        return;
                    } else if (which == 1) {
                        searchFavoriteOnly = true;
                        searchTrash = false;
                        selectedFolder = "";
                        selectedTag = "";
                    } else if (which == 2) {
                        selectSpecialFolder("__uncategorized__");
                        return;
                    } else if (which == 3) {
                        selectSpecialTag("__untagged__");
                        return;
                    } else if (which == 4) {
                        searchFavoriteOnly = false;
                        searchTrash = true;
                        selectedFolder = "";
                        selectedTag = "";
                    } else if (which < tagStart) {
                        selectTreePath(library.folders.get(which - folderStart), false);
                        return;
                    } else if (which < createFolderIndex) {
                        selectTreePath(library.tags.get(which - tagStart), true);
                        return;
                    } else if (which == createFolderIndex) {
                        folderDialog();
                        return;
                    } else if (which == createTagIndex) {
                        tagDialog("");
                        return;
                    } else {
                        settingsDialog();
                        return;
                    }
                    renderLibrary();
                }).show();
    }

    private void libraryMenu(View anchor) {
        LinearLayout surface = popupSurface();
        popupItem(surface, R.drawable.ui_create_note, "新建笔记", TEXT, ICON, 16,
                () -> createNoteMenu(anchor));
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_import_file, "从 PDF / 图片 / GalaxyNote 导入",
                TEXT, ICON, 16, this::chooseImportFile);
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_create_sub_folder, "新建文件夹", TEXT, ICON, 16,
                () -> folderDialog(""));
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_create_sub_tag, "新建标签", TEXT, ICON, 16,
                () -> tagDialog(""));
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_settings, "设置", TEXT, ICON, 16, this::settingsDialog);
        showPopup(anchor, surface, 240, true);
    }

    private void createNoteMenu(View anchor) {
        LinearLayout surface = popupSurface();
        popupItem(surface, R.drawable.ui_create_note, "新建笔记", TEXT, ICON, 16,
                () -> createNamedNote(false));
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_create_unbounded, "无界笔记", TEXT, ICON, 16,
                () -> createNamedNote(true));
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_import_file, "导入文件", TEXT, ICON, 16,
                this::chooseImportFile);
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_import_image, "导入图片", TEXT, ICON, 16,
                this::chooseImportImage);
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_camera, "拍照", TEXT, ICON, 16, () -> {
            Intent intent = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
            if (intent.resolveActivity(getPackageManager()) != null) {
                try {
                    startActivity(intent);
                } catch (ActivityNotFoundException error) {
                    Toast.makeText(this, "没有可用的相机应用", Toast.LENGTH_SHORT).show();
                }
            } else {
                Toast.makeText(this, "没有可用的相机应用", Toast.LENGTH_SHORT).show();
            }
        });
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_create_sub_folder, "新建文件夹", TEXT, ICON, 16,
                () -> folderDialog(""));
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_create_note, "快捷笔记", TEXT, ICON, 16,
                () -> createNamedNote(false));
        showPopup(anchor, surface, 240, true);
    }

    private void editorMenu(View anchor) {
        LinearLayout surface = popupSurface();
        popupItem(surface, R.drawable.ui_export, "导出笔记…", TEXT, ICON, 16, this::exportDialog);
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_edit, "重命名笔记", TEXT, ICON, 16, () -> renameNote());
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_add_page, "新页面", TEXT, ICON, 16, () -> addPage());
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_settings, "页面和纸张", TEXT, ICON, 16, () -> pageSettings());
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_layer, "图层", TEXT, ICON, 16,
                () -> openEditorPanel("layers"));
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_library, "页面目录", TEXT, ICON, 16, () -> pageSidebar());
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_check_circle, "页面书签", TEXT, ICON, 16,
                () -> openEditorPanel("bookmarks"));
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_slide_bar, splitEditor ? "关闭双画布" : "开启双画布",
                splitEditor ? ACCENT : TEXT, splitEditor ? ACCENT : ICON, 16, this::toggleSplitEditor);
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_mic, "录音", TEXT, ICON, 16, () -> startRecording());
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_cloud, "录音列表", TEXT, ICON, 16, () -> recordingsDialog());
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_lock, current.locked ? "解锁笔记" : "锁定笔记",
                TEXT, ICON, 16, () -> {
                    current.locked = !current.locked;
                    if (board != null) board.locked = current.locked;
                    if (secondaryBoard != null) secondaryBoard.locked = current.locked;
                    saveAsync();
                    Toast.makeText(this, current.locked ? "笔记已锁定" : "笔记已解锁",
                            Toast.LENGTH_SHORT).show();
                });
        popupDivider(surface, 16);
        popupItem(surface, R.drawable.ui_settings, "关于 GalaxyNote", TEXT, ICON, 16, () -> aboutDialog());
        showPopup(anchor, surface, 240, true);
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
                        else showEditor();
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
        final String[] selectedPaper = {"blank"};
        final int[] selectedColor = {0xfffffefa};
        final int[] selectedCover = {Notebook.COVERS[library.notes.size() % Notebook.COVERS.length]};
        final String[] enteredTags = {""};
        final String[] selectedCategory = {"基本"};
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout screen = column();
        screen.setBackgroundColor(BG);
        LinearLayout top = row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(16), 0, dp(16), 0);
        top.setBackgroundColor(BG);
        TextView cancel = new TextView(this);
        cancel.setText("取消");
        cancel.setTextSize(15);
        cancel.setTextColor(ACCENT);
        cancel.setGravity(Gravity.CENTER);
        cancel.setOnClickListener(v -> dialog.dismiss());
        top.addView(cancel, new LinearLayout.LayoutParams(dp(68), dp(48)));
        TextView screenTitle = new TextView(this);
        screenTitle.setText(infinite ? "新建无界笔记" : "新建笔记");
        screenTitle.setTextSize(18);
        screenTitle.setTextColor(TEXT);
        screenTitle.setGravity(Gravity.CENTER);
        screenTitle.setTypeface(null, Typeface.BOLD);
        top.addView(screenTitle, new LinearLayout.LayoutParams(0, -1, 1));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        LinearLayout content = column();
        content.setPadding(dp(20), dp(8), dp(20), dp(36));

        HorizontalScrollView heroScroll = new HorizontalScrollView(this);
        heroScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout hero = row();
        hero.setGravity(Gravity.TOP);

        LinearLayout coverTile = column();
        coverTile.setGravity(Gravity.CENTER_HORIZONTAL);
        coverTile.setPadding(dp(12), dp(12), dp(12), dp(10));
        coverTile.setBackground(rounded(PANEL_RAISED, 12, DIVIDER));
        FrameLayout coverPreview = new FrameLayout(this);
        GradientDrawable coverBg = rounded(selectedCover[0], 8, 0);
        coverPreview.setBackground(coverBg);
        View coverBand = new View(this);
        coverBand.setBackgroundColor(0xccffffff);
        coverPreview.addView(coverBand, new FrameLayout.LayoutParams(-1, dp(36), Gravity.CENTER_VERTICAL));
        TextView coverStar = new TextView(this);
        coverStar.setText("✦");
        coverStar.setTextSize(18);
        coverStar.setTextColor(selectedCover[0]);
        coverStar.setGravity(Gravity.CENTER);
        coverPreview.addView(coverStar, new FrameLayout.LayoutParams(-1, dp(36), Gravity.CENTER_VERTICAL));
        coverTile.addView(coverPreview, new LinearLayout.LayoutParams(dp(126), dp(162)));
        TextView coverLabel = new TextView(this);
        coverLabel.setText("封面");
        coverLabel.setTextSize(14);
        coverLabel.setTextColor(TEXT);
        coverLabel.setGravity(Gravity.CENTER);
        coverTile.addView(coverLabel, new LinearLayout.LayoutParams(-1, dp(38)));
        coverTile.setOnClickListener(v -> {
            int index = 0;
            for (int i = 0; i < Notebook.COVERS.length; i++) {
                if (Notebook.COVERS[i] == selectedCover[0]) index = (i + 1) % Notebook.COVERS.length;
            }
            selectedCover[0] = Notebook.COVERS[index];
            coverBg.setColor(selectedCover[0]);
            coverStar.setTextColor(selectedCover[0]);
        });
        hero.addView(coverTile, new LinearLayout.LayoutParams(dp(154), dp(232)));

        LinearLayout paperTile = column();
        paperTile.setGravity(Gravity.CENTER_HORIZONTAL);
        paperTile.setPadding(dp(12), dp(12), dp(12), dp(10));
        paperTile.setBackground(rounded(PANEL_RAISED, 12, ACCENT));
        TemplatePreviewView heroPaper = new TemplatePreviewView(selectedPaper[0], selectedColor[0], false);
        paperTile.addView(heroPaper, new LinearLayout.LayoutParams(dp(126), dp(162)));
        TextView paperLabel = new TextView(this);
        paperLabel.setText("纸张");
        paperLabel.setTextSize(14);
        paperLabel.setTextColor(ACCENT);
        paperLabel.setGravity(Gravity.CENTER);
        paperTile.addView(paperLabel, new LinearLayout.LayoutParams(-1, dp(38)));
        LinearLayout.LayoutParams paperTileParams = new LinearLayout.LayoutParams(dp(154), dp(232));
        paperTileParams.leftMargin = dp(10);
        hero.addView(paperTile, paperTileParams);

        LinearLayout properties = column();
        properties.setPadding(dp(16), dp(14), dp(16), dp(12));
        properties.setBackground(rounded(PANEL_RAISED, 12, DIVIDER));
        EditText titleInput = new EditText(this);
        titleInput.setHint("输入笔记标题");
        titleInput.setHintTextColor(MUTED);
        titleInput.setTextColor(TEXT);
        titleInput.setTextSize(15);
        titleInput.setSingleLine(true);
        titleInput.setPadding(dp(14), 0, dp(14), 0);
        titleInput.setBackground(rounded(PANEL, 8, DIVIDER));
        properties.addView(titleInput, new LinearLayout.LayoutParams(-1, dp(46)));
        TextView tagsValue = new TextView(this);
        LinearLayout tagRow = row();
        tagRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView tagLabel = new TextView(this);
        tagLabel.setText("标签");
        tagLabel.setTextSize(14);
        tagLabel.setTextColor(TEXT);
        tagRow.addView(tagLabel, new LinearLayout.LayoutParams(0, -1, 1));
        tagsValue.setText("＋");
        tagsValue.setTextSize(16);
        tagsValue.setTextColor(MUTED);
        tagsValue.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        tagRow.addView(tagsValue, new LinearLayout.LayoutParams(-2, -1));
        tagRow.setOnClickListener(v -> {
            EditText tagInput = new EditText(this);
            tagInput.setHint("用逗号分隔多个标签");
            tagInput.setText(enteredTags[0]);
            new AlertDialog.Builder(this).setTitle("标签").setView(tagInput)
                    .setNegativeButton("取消", null).setPositiveButton("确定", (d, w) -> {
                        enteredTags[0] = tagInput.getText().toString().trim();
                        tagsValue.setText(enteredTags[0].isEmpty() ? "＋" : enteredTags[0]);
                    }).show();
        });
        properties.addView(tagRow, new LinearLayout.LayoutParams(-1, dp(48)));
        properties.addView(createNotePropertyRow("封面", "点击左侧封面预览更换", null),
                new LinearLayout.LayoutParams(-1, dp(48)));
        properties.addView(createNotePropertyRow("格式", "竖向，A4", null),
                new LinearLayout.LayoutParams(-1, dp(48)));
        properties.addView(createNotePropertyRow("文档语言", "简体中文", null),
                new LinearLayout.LayoutParams(-1, dp(48)));
        LinearLayout.LayoutParams propParams = new LinearLayout.LayoutParams(dp(420), dp(232));
        propParams.leftMargin = dp(16);
        hero.addView(properties, propParams);
        heroScroll.addView(hero);
        content.addView(heroScroll, new LinearLayout.LayoutParams(-1, dp(244)));
        ArrayList<TemplatePreviewView> templateViews = new ArrayList<>();

        View divider = new View(this);
        divider.setBackgroundColor(DIVIDER);
        content.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));

        LinearLayout templateHeader = row();
        templateHeader.setGravity(Gravity.CENTER_VERTICAL);
        templateHeader.setPadding(dp(4), 0, dp(4), 0);
        TextView templateTitle = new TextView(this);
        templateTitle.setText("纸张模板");
        templateTitle.setTextSize(16);
        templateTitle.setTextColor(TEXT);
        templateTitle.setTypeface(null, Typeface.BOLD);
        templateHeader.addView(templateTitle, new LinearLayout.LayoutParams(dp(96), -1));
        View headerDivider = new View(this);
        headerDivider.setBackgroundColor(DIVIDER);
        templateHeader.addView(headerDivider, new LinearLayout.LayoutParams(dp(1), dp(18)));
        TextView colorTitle = new TextView(this);
        colorTitle.setText("颜色");
        colorTitle.setTextSize(14);
        colorTitle.setTextColor(TEXT);
        colorTitle.setPadding(dp(16), 0, dp(8), 0);
        colorTitle.setGravity(Gravity.CENTER_VERTICAL);
        templateHeader.addView(colorTitle, new LinearLayout.LayoutParams(dp(60), -1));
        int[] paperColors = {0xfffffefa, 0xffffffff, 0xfff4f4f4, 0xffeef2f7, 0xfff7efef, 0xffeef6f0};
        ArrayList<View> colorDots = new ArrayList<>();
        for (int i = 0; i < paperColors.length; i++) {
            int color = paperColors[i];
            FrameLayout holder = new FrameLayout(this);
            View dot = new View(this);
            dot.setBackground(oval(color));
            holder.addView(dot, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
            holder.setTag(color);
            holder.setOnClickListener(v -> {
                selectedColor[0] = color;
                heroPaper.setPaperColor(color);
                for (TemplatePreviewView view : templateViews) view.setPaperColor(color);
                for (View item : colorDots) {
                    boolean active = Integer.valueOf(color).equals(item.getTag());
                    GradientDrawable bg = oval(active ? ACCENT_DIM : Color.TRANSPARENT);
                    if (active) bg.setStroke(dp(1.5f), ACCENT);
                    item.setBackground(bg);
                }
            });
            colorDots.add(holder);
            templateHeader.addView(holder, new LinearLayout.LayoutParams(dp(32), dp(40)));
        }
        content.addView(templateHeader, new LinearLayout.LayoutParams(-1, dp(50)));

        HorizontalScrollView categoryScroll = new HorizontalScrollView(this);
        categoryScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout categories = row();
        categories.setPadding(dp(4), 0, dp(4), dp(8));
        String[] categoryNames = {"基本", "学习", "计划", "工作", "生活", "书写", "专业"};
        ArrayList<TextView> categoryViews = new ArrayList<>();
        LinearLayout templateStrip = row();
        final Runnable[] refreshTemplates = new Runnable[1];
        refreshTemplates[0] = () -> {
            templateStrip.removeAllViews();
            templateViews.clear();
            String[][] options = paperOptionsForCategory(selectedCategory[0]);
            for (String[] option : options) {
                String labelValue = option[0];
                String paperValue = option[1];
                LinearLayout card = column();
                card.setGravity(Gravity.CENTER_HORIZONTAL);
                card.setPadding(dp(8), dp(8), dp(8), dp(8));
                TemplatePreviewView preview = new TemplatePreviewView(paperValue, selectedColor[0], false);
                preview.paper = paperValue;
                templateViews.add(preview);
                card.addView(preview, new LinearLayout.LayoutParams(dp(104), dp(138)));
                TextView label = new TextView(this);
                label.setText(labelValue);
                label.setTextSize(12);
                label.setTextColor(MUTED);
                label.setGravity(Gravity.CENTER);
                card.addView(label, new LinearLayout.LayoutParams(-1, dp(30)));
                card.setOnClickListener(v -> {
                    selectedPaper[0] = paperValue;
                    heroPaper.paper = paperValue;
                    heroPaper.setSelectedStyle(false);
                    heroPaper.invalidate();
                    for (TemplatePreviewView view : templateViews) {
                        view.setSelectedStyle(paperValue.equals(view.paper));
                    }
                });
                templateStrip.addView(card, new LinearLayout.LayoutParams(dp(120), dp(184)));
            }
            for (TemplatePreviewView view : templateViews) {
                view.setSelectedStyle(view.paper.equals(selectedPaper[0]));
            }
        };
        TextView section = new TextView(this);
        section.setText(selectedCategory[0]);
        section.setTextSize(14);
        section.setTextColor(TEXT);
        section.setTypeface(null, Typeface.BOLD);
        for (String categoryName : categoryNames) {
            TextView chip = new TextView(this);
            chip.setText(categoryName);
            chip.setTextSize(13);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(18), 0, dp(18), 0);
            chip.setTag(categoryName);
            boolean active = selectedCategory[0].equals(categoryName);
            chip.setBackground(ripple(rounded(active ? ACCENT_DIM : PANEL_RAISED,
                    18, active ? ACCENT : 0), 0x22625aff));
            chip.setTextColor(active ? ACCENT : TEXT);
            chip.setOnClickListener(v -> {
                selectedCategory[0] = categoryName;
                section.setText(categoryName);
                for (TextView item : categoryViews) {
                    boolean chipActive = categoryName.equals(item.getTag());
                    item.setTextColor(chipActive ? ACCENT : TEXT);
                    item.setBackground(ripple(rounded(chipActive ? ACCENT_DIM : PANEL_RAISED,
                            18, chipActive ? ACCENT : 0), 0x22625aff));
                }
                refreshTemplates[0].run();
            });
            categoryViews.add(chip);
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(-2, dp(34));
            chipParams.rightMargin = dp(10);
            categories.addView(chip, chipParams);
        }
        categoryScroll.addView(categories);
        content.addView(categoryScroll, new LinearLayout.LayoutParams(-1, dp(48)));

        content.addView(section, new LinearLayout.LayoutParams(-1, dp(38)));
        HorizontalScrollView templateScroll = new HorizontalScrollView(this);
        templateScroll.setHorizontalScrollBarEnabled(false);
        templateScroll.addView(templateStrip);
        content.addView(templateScroll, new LinearLayout.LayoutParams(-1, dp(190)));
        refreshTemplates[0].run();

        scroll.addView(content);
        screen.addView(top, new LinearLayout.LayoutParams(-1, dp(56)));
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        GradientDrawable createBg = rounded(ACCENT, 8, 0);
        TextView create = new TextView(this);
        create.setText("创建");
        create.setTextSize(14);
        create.setTextColor(Color.WHITE);
        create.setGravity(Gravity.CENTER);
        create.setBackground(ripple(createBg, 0x66ffffff));
        create.setOnClickListener(v -> {
            String name = titleInput.getText().toString().trim();
            Notebook note = new Notebook(name.isEmpty() ? "未命名笔记" : name);
            note.cover = selectedCover[0];
            note.tags = enteredTags[0];
            Notebook.Page page = new Notebook.Page();
            page.infinite = infinite;
            page.paper = selectedPaper[0];
            page.color = selectedColor[0];
            if (infinite) page.paper = "blank";
            note.pages.add(page);
            library.notes.add(note);
            library.ensureTagPaths();
            saveAsync();
            dialog.dismiss();
            openNote(note);
        });
        LinearLayout.LayoutParams createParams = new LinearLayout.LayoutParams(dp(72), dp(34));
        createParams.rightMargin = dp(4);
        top.addView(create, createParams);

        dialog.setContentView(screen);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            window.setBackgroundDrawable(new ColorDrawable(BG));
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setStatusBarColor(BG);
            window.setNavigationBarColor(BG);
        }
    }

    private LinearLayout createNotePropertyRow(String labelText, String valueText, View.OnClickListener action) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setBackground(ripple(null, 0x14625aff));
        TextView label = new TextView(this);
        label.setText(labelText);
        label.setTextSize(14);
        label.setTextColor(TEXT);
        label.setGravity(Gravity.CENTER_VERTICAL);
        item.addView(label, new LinearLayout.LayoutParams(0, -1, 1));
        TextView value = new TextView(this);
        value.setText(valueText);
        value.setTextSize(13);
        value.setTextColor(MUTED);
        value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        item.addView(value, new LinearLayout.LayoutParams(-2, -1));
        if (action != null) item.setOnClickListener(action);
        return item;
    }

    private String[][] paperOptionsForCategory(String category) {
        return switch (category) {
            case "学习" -> new String[][]{
                    {"康奈尔", "cornell"}, {"中格纹", "grid_medium"}, {"宽横线", "ruled_wide"},
                    {"点阵", "dot"}, {"空白", "blank"}
            };
            case "计划" -> new String[][]{
                    {"日计划", "daily"}, {"小格纹", "grid_small"}, {"窄横线", "ruled_narrow"}, {"空白", "blank"}
            };
            case "工作" -> new String[][]{
                    {"中格纹", "grid_medium"}, {"小格纹", "grid_small"}, {"窄横线", "ruled_narrow"},
                    {"康奈尔", "cornell"}, {"空白", "blank"}
            };
            case "生活" -> new String[][]{
                    {"空白", "blank"}, {"点阵", "dot"}, {"小格纹", "grid_small"}, {"宽横线", "ruled_wide"}
            };
            case "书写" -> new String[][]{
                    {"五线谱", "music"}, {"窄横线", "ruled_narrow"}, {"宽横线", "ruled_wide"}, {"中格纹", "grid_medium"}
            };
            case "专业" -> new String[][]{
                    {"等距", "isometric"}, {"小格纹", "grid_small"}, {"中格纹", "grid_medium"}, {"空白", "blank"}
            };
            default -> new String[][]{
                    {"空白", "blank"}, {"窄横线", "ruled_narrow"}, {"宽横线", "ruled_wide"},
                    {"小格纹", "grid_small"}, {"中格纹", "grid_medium"}, {"点阵", "dot"}
            };
        };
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
                    library.ensureFolderPaths();
                    library.ensureTagPaths();
                    saveAsync(); if (libraryMode) renderLibrary();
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
                new String[]{"空白", "点阵", "窄横线", "宽横线", "小格纹", "中格纹",
                        "横线", "方格", "康奈尔", "五线谱", "等距", "日计划"}));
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

    private final class TemplatePreviewView extends View {
        String paper;
        int paperColor;
        boolean selected;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        TemplatePreviewView(String paper, int paperColor, boolean selected) {
            super(MainActivity.this);
            this.paper = paper;
            this.paperColor = paperColor;
            this.selected = selected;
        }

        void setSelectedStyle(boolean value) {
            selected = value;
            invalidate();
        }

        void setPaperColor(int color) {
            paperColor = color;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float density = getResources().getDisplayMetrics().density;
            float inset = 2f * density;
            RectF sheet = new RectF(inset, inset, getWidth() - inset, getHeight() - inset);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(paperColor);
            canvas.drawRoundRect(sheet, 5f * density, 5f * density, paint);

            int saved = canvas.save();
            canvas.clipRect(sheet.left + 9f * density, sheet.top + 9f * density,
                    sheet.right - 9f * density, sheet.bottom - 9f * density);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, 0.8f * density));
            paint.setColor(0xffc8cbd3);
            float left = sheet.left + 9f * density;
            float top = sheet.top + 9f * density;
            float right = sheet.right - 9f * density;
            float bottom = sheet.bottom - 9f * density;
            switch (paper) {
                case "ruled_narrow", "ruled_wide", "ruled" -> {
                    float step = paper.equals("ruled_wide") ? 15f : paper.equals("ruled_narrow") ? 9f : 11f;
                    for (float y = top + step * density; y < bottom; y += step * density) {
                        canvas.drawLine(left, y, right, y, paint);
                    }
                }
                case "grid_small", "grid_medium", "grid" -> {
                    float step = (paper.equals("grid_small") ? 7f : paper.equals("grid_medium") ? 11f : 10f) * density;
                    for (float x = left + step; x < right; x += step) canvas.drawLine(x, top, x, bottom, paint);
                    for (float y = top + step; y < bottom; y += step) canvas.drawLine(left, y, right, y, paint);
                }
                case "dot" -> {
                    paint.setStyle(Paint.Style.FILL);
                    float step = 11f * density;
                    for (float x = left + step; x < right; x += step) {
                        for (float y = top + step; y < bottom; y += step) {
                            canvas.drawCircle(x, y, 0.9f * density, paint);
                        }
                    }
                }
                case "cornell" -> {
                    float splitY = top + (bottom - top) * 0.3f;
                    float splitX = left + (right - left) * 0.28f;
                    canvas.drawLine(left, splitY, right, splitY, paint);
                    canvas.drawLine(splitX, top, splitX, bottom, paint);
                    for (float y = splitY + 10f * density; y < bottom; y += 10f * density) {
                        canvas.drawLine(splitX, y, right, y, paint);
                    }
                }
                case "music" -> {
                    for (float y = top + 8f * density; y < bottom; y += 24f * density) {
                        for (int line = 0; line < 5; line++) {
                            float ly = y + line * 3f * density;
                            canvas.drawLine(left, ly, right, ly, paint);
                        }
                    }
                }
                case "isometric" -> {
                    float step = 14f * density;
                    for (float offset = -getHeight(); offset < getWidth() + getHeight(); offset += step) {
                        canvas.drawLine(left + offset, top, left + offset - (bottom - top), bottom, paint);
                        canvas.drawLine(right - offset, top, right - offset + (bottom - top), bottom, paint);
                    }
                }
                case "daily" -> {
                    float midX = (left + right) * 0.5f;
                    float midY = (top + bottom) * 0.5f;
                    canvas.drawLine(midX, top, midX, bottom, paint);
                    canvas.drawLine(left, midY, right, midY, paint);
                    canvas.drawLine(left, top + (bottom - top) * 0.25f, right,
                            top + (bottom - top) * 0.25f, paint);
                }
                default -> {
                }
            }
            canvas.restoreToCount(saved);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(selected ? 2f * density : Math.max(1f, 0.7f * density));
            paint.setColor(selected ? ACCENT : DIVIDER);
            canvas.drawRoundRect(sheet, 5f * density, 5f * density, paint);

            if (selected) {
                float cx = 18f * density;
                float cy = getHeight() - 18f * density;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(ACCENT);
                canvas.drawCircle(cx, cy, 9f * density, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.6f * density);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(Color.WHITE);
                canvas.drawLine(cx - 4f * density, cy, cx - 1f * density, cy + 3f * density, paint);
                canvas.drawLine(cx - 1f * density, cy + 3f * density, cx + 5f * density, cy - 3f * density, paint);
            }
        }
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
            float footer = number >= 0 ? dp(14) : 0;
            float horizontalPadding = number >= 0 ? dp(6) : 0;
            float verticalPadding = number >= 0 ? dp(6) : dp(1);
            float scale = Math.min((getWidth() - horizontalPadding) / (float) page.width,
                    (getHeight() - footer - verticalPadding) / (float) page.height);
            scale = Math.max(.01f, scale);
            float left = (getWidth() - page.width * scale) * .5f;
            float top = Math.max(0, (getHeight() - footer - page.height * scale) * .5f);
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
