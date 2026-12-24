package io.github.nanawwa.galaxynote;

import android.content.Context;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

final class Library {
    private final AtomicFile file;
    final File assets;
    final ArrayList<Notebook> notes = new ArrayList<>();
    final ArrayList<String> folders = new ArrayList<>();
    final ArrayList<String> tags = new ArrayList<>();

    Library(Context context) {
        file = new AtomicFile(new File(context.getFilesDir(), "library.json"));
        assets = new File(context.getFilesDir(), "assets");
    }

    void load() throws IOException, JSONException {
        if (!file.getBaseFile().exists() && !new File(file.getBaseFile() + ".bak").exists()) return;
        JSONObject data = new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
        JSONArray savedNotes = data.getJSONArray("notes");
        ArrayList<Notebook> restored = new ArrayList<>();
        for (int i = 0; i < savedNotes.length(); i++) restored.add(Notebook.decode(savedNotes.getJSONObject(i)));
        notes.clear();
        notes.addAll(restored);
        folders.clear();
        JSONArray savedFolders = data.optJSONArray("folders");
        if (savedFolders != null) {
            for (int i = 0; i < savedFolders.length(); i++) {
                addFolderPath(savedFolders.getString(i));
            }
        }
        tags.clear();
        JSONArray savedTags = data.optJSONArray("tags");
        if (savedTags != null) {
            for (int i = 0; i < savedTags.length(); i++) tags.add(savedTags.getString(i));
        }
        ensureTagPaths();
    }

    void ensureTagPaths() {
        ArrayList<String> savedPaths = new ArrayList<>(tags);
        tags.clear();
        for (String path : savedPaths) addTagPath(path);
        for (Notebook note : notes) {
            for (String value : note.tags.split(",")) {
                addTagPath(value);
            }
        }
    }

    private void addTagPath(String path) {
        StringBuilder parent = new StringBuilder();
        for (String part : path == null ? new String[0] : path.split("/")) {
            String name = part.trim();
            if (name.isEmpty()) continue;
            if (parent.length() > 0) parent.append('/');
            parent.append(name);
            String value = parent.toString();
            if (!tags.contains(value)) tags.add(value);
        }
    }

    void ensureFolderPaths() {
        ArrayList<String> saved = new ArrayList<>(folders);
        folders.clear();
        for (String path : saved) addFolderPath(path);
        for (Notebook note : notes) {
            addFolderPath(note.folder);
        }
    }

    private void addFolderPath(String path) {
        StringBuilder parent = new StringBuilder();
        for (String part : path == null ? new String[0] : path.split("/")) {
            String name = part.trim();
            if (name.isEmpty()) continue;
            if (parent.length() > 0) parent.append('/');
            parent.append(name);
            String value = parent.toString();
            if (!folders.contains(value)) folders.add(value);
        }
    }

    byte[] snapshot() throws JSONException {
        JSONArray data = new JSONArray();
        for (Notebook note : notes) data.put(note.encode());
        return new JSONObject().put("schema", 1).put("notes", data)
                .put("folders", new JSONArray(folders)).put("tags", new JSONArray(tags))
                .toString().getBytes(StandardCharsets.UTF_8);
    }

    void save(byte[] data) throws IOException {
        FileOutputStream output = file.startWrite();
        try {
            output.write(data);
            file.finishWrite(output);
        } catch (IOException error) {
            file.failWrite(output);
            throw error;
        }
    }

    File asset(String name) throws IOException {
        if (!name.matches("[a-f0-9-]{36}\\.(image|pdf|m4a)")) throw new IOException("Invalid media name");
        if (!assets.isDirectory() && !assets.mkdirs() && !assets.isDirectory()) {
            throw new IOException("Unable to create media directory");
        }
        return new File(assets, name);
    }
}
