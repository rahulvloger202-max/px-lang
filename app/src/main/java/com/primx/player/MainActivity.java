package com.primx.player;

import android.app.Activity;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final int REQ_MEDIA_PERM = 101;
    private static final int REQ_PICK_VIDEO = 102;

    private TextView txtVideoCount;
    private TextView btnSort;
    private EditText etSearch;
    private LinearLayout folderChipsContainer;
    private ListView videoListView;
    private LinearLayout emptyLayout;
    private TextView txtEmptyMsg;
    private TextView btnGrantPerm;

    private VideoAdapter adapter;
    private final List<VideoItem> allVideos = new ArrayList<>();
    private final List<VideoItem> filteredVideos = new ArrayList<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private String selectedFolder = "All";
    private String searchQuery = "";
    private int sortMode = 0; // 0 = Newest, 1 = Name, 2 = Size

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        txtVideoCount = findViewById(R.id.txtVideoCount);
        btnSort = findViewById(R.id.btnSort);
        etSearch = findViewById(R.id.etSearch);
        folderChipsContainer = findViewById(R.id.folderChipsContainer);
        videoListView = findViewById(R.id.videoListView);
        emptyLayout = findViewById(R.id.emptyLayout);
        txtEmptyMsg = findViewById(R.id.txtEmptyMsg);
        btnGrantPerm = findViewById(R.id.btnGrantPerm);

        adapter = new VideoAdapter(this);
        videoListView.setAdapter(adapter);

        videoListView.setOnItemClickListener((parent, view, position, id) -> openPlayerAt(position));

        btnSort.setOnClickListener(v -> {
            sortMode = (sortMode + 1) % 3;
            btnSort.setText(sortMode == 0 ? "Sort: Newest" : (sortMode == 1 ? "Sort: Name" : "Sort: Size"));
            applyFilterAndSort();
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim().toLowerCase(Locale.US) : "";
                applyFilterAndSort();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        btnGrantPerm.setOnClickListener(v -> requestVideoPermission());
        findViewById(R.id.btnPickEmpty).setOnClickListener(v -> openFilePicker());
        findViewById(R.id.btnOpenFile).setOnClickListener(v -> openFilePicker());

        if (hasVideoPermission()) {
            loadVideosAsync();
        } else {
            showPermissionState();
            requestVideoPermission();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (hasVideoPermission()) {
            if (allVideos.isEmpty()) {
                loadVideosAsync();
            } else {
                adapter.notifyDataSetChanged();
            }
        }
    }

    private String requiredPermission() {
        return Build.VERSION.SDK_INT >= 33
                ? "android.permission.READ_MEDIA_VIDEO"
                : "android.permission.READ_EXTERNAL_STORAGE";
    }

    private boolean hasVideoPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        return checkSelfPermission(requiredPermission()) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestVideoPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            requestPermissions(new String[]{requiredPermission()}, REQ_MEDIA_PERM);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MEDIA_PERM) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                loadVideosAsync();
            } else {
                showPermissionState();
            }
        }
    }

    private void showPermissionState() {
        txtVideoCount.setText("Permission required to list videos");
        videoListView.setVisibility(View.GONE);
        emptyLayout.setVisibility(View.VISIBLE);
        txtEmptyMsg.setText("Allow video permission to scan your device, or pick any video directly.");
        btnGrantPerm.setVisibility(View.VISIBLE);
    }

    private void openFilePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("video/*");
        startActivityForResult(intent, REQ_PICK_VIDEO);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_VIDEO && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignored) {}
            Intent player = new Intent(this, PlayerActivity.class);
            player.setData(uri);
            player.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(player);
        }
    }

    private void loadVideosAsync() {
        txtVideoCount.setText("Scanning videos...");
        Executors.newSingleThreadExecutor().execute(() -> {
            List<VideoItem> loaded = new ArrayList<>();
            String[] projection = new String[]{
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DATE_ADDED,
                    "bucket_display_name"
            };

            try (Cursor c = getContentResolver().query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    null,
                    null,
                    MediaStore.Video.Media.DATE_ADDED + " DESC")) {

                if (c != null) {
                    int colId = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
                    int colName = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME);
                    int colDur = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION);
                    int colSize = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE);
                    int colDate = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED);
                    int colBucket = c.getColumnIndex("bucket_display_name");

                    while (c.moveToNext()) {
                        long id = c.getLong(colId);
                        String name = c.getString(colName);
                        long dur = c.getLong(colDur);
                        long size = c.getLong(colSize);
                        long date = c.getLong(colDate);
                        String folder = colBucket >= 0 ? c.getString(colBucket) : "Videos";
                        Uri contentUri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id);
                        loaded.add(new VideoItem(id, contentUri, name, folder, dur, size, date));
                    }
                }
            } catch (Throwable ignored) {}

            mainHandler.post(() -> {
                allVideos.clear();
                allVideos.addAll(loaded);
                rebuildFolderChips();
                applyFilterAndSort();
            });
        });
    }

    private void rebuildFolderChips() {
        folderChipsContainer.removeAllViews();
        Set<String> folders = new LinkedHashSet<>();
        folders.add("All");
        for (VideoItem item : allVideos) {
            folders.add(item.folder);
        }
        if (!folders.contains(selectedFolder)) {
            selectedFolder = "All";
        }

        float d = getResources().getDisplayMetrics().density;
        for (final String folder : folders) {
            TextView chip = new TextView(this);
            chip.setText(folder);
            chip.setTextSize(12f);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding((int) (14 * d), (int) (7 * d), (int) (14 * d), (int) (7 * d));

            boolean active = folder.equals(selectedFolder);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(999f);
            if (active) {
                bg.setColor(Color.parseColor("#0EA5E9"));
                chip.setTextColor(Color.WHITE);
            } else {
                bg.setColor(Color.parseColor("#182132"));
                bg.setStroke((int) d, Color.parseColor("#2A3954"));
                chip.setTextColor(Color.parseColor("#CBD5E1"));
            }
            chip.setBackground(bg);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (int) (8 * d);
            chip.setLayoutParams(lp);

            chip.setOnClickListener(v -> {
                selectedFolder = folder;
                rebuildFolderChips();
                applyFilterAndSort();
            });
            folderChipsContainer.addView(chip);
        }
    }

    private void applyFilterAndSort() {
        filteredVideos.clear();
        for (VideoItem item : allVideos) {
            boolean folderMatch = "All".equals(selectedFolder) || selectedFolder.equals(item.folder);
            boolean queryMatch = searchQuery.isEmpty()
                    || item.title.toLowerCase(Locale.US).contains(searchQuery)
                    || item.folder.toLowerCase(Locale.US).contains(searchQuery);
            if (folderMatch && queryMatch) {
                filteredVideos.add(item);
            }
        }

        Collections.sort(filteredVideos, new Comparator<VideoItem>() {
            @Override
            public int compare(VideoItem a, VideoItem b) {
                if (sortMode == 1) return a.title.compareToIgnoreCase(b.title);
                if (sortMode == 2) return Long.compare(b.sizeBytes, a.sizeBytes);
                return Long.compare(b.dateAddedSec, a.dateAddedSec);
            }
        });

        adapter.setItems(filteredVideos);
        txtVideoCount.setText(filteredVideos.size() + " videos" + ("All".equals(selectedFolder) ? "" : " in " + selectedFolder));

        if (filteredVideos.isEmpty()) {
            videoListView.setVisibility(View.GONE);
            emptyLayout.setVisibility(View.VISIBLE);
            txtEmptyMsg.setText(allVideos.isEmpty() ? "No videos found on this device." : "No matching videos found.");
            btnGrantPerm.setVisibility(View.GONE);
        } else {
            emptyLayout.setVisibility(View.GONE);
            videoListView.setVisibility(View.VISIBLE);
        }
    }

    private void openPlayerAt(int position) {
        if (position < 0 || position >= filteredVideos.size()) return;
        ArrayList<String> uris = new ArrayList<>();
        ArrayList<String> titles = new ArrayList<>();
        for (VideoItem v : filteredVideos) {
            uris.add(v.uri.toString());
            titles.add(v.title);
        }
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_URIS, uris);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_TITLES, titles);
        intent.putExtra(PlayerActivity.EXTRA_INDEX, position);
        startActivity(intent);
    }
}