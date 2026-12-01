package org.libsdl.app;

import android.app.ProgressDialog;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import androidx.documentfile.provider.DocumentFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class BF1942Activity extends SDLActivity {
    private static final String TAG = "BF1942Activity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Install assets before SDLActivity starts the native SDL thread.
        // Otherwise native main() can race this copy and fail during startup.
        copyBundledAssets("engine_assets", new File(getFilesDir(), "assets"));
        super.onCreate(savedInstanceState);
    }

    private void copyBundledAssets(String assetPath, File destination) {
        try {
            String[] children = getAssets().list(assetPath);
            if (children != null && children.length > 0) {
                if (!destination.exists() && !destination.mkdirs()) {
                    throw new IOException("Cannot create " + destination);
                }
                for (String child : children) {
                    copyBundledAssets(assetPath + "/" + child, new File(destination, child));
                }
            } else {
                File parent = destination.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    throw new IOException("Cannot create " + parent);
                }
                try (InputStream input = getAssets().open(assetPath);
                     FileOutputStream output = new FileOutputStream(destination)) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        output.write(buffer, 0, count);
                    }
                }
            }
        } catch (IOException e) {
            Log.e(TAG, "Could not install bundled engine assets: " + assetPath, e);
        }
    }


    private static final int REQUEST_PICK_GAME_FOLDER = 1942;
    private volatile Uri pickedGameFolder;
    private volatile boolean folderPickerFinished;
    private CountDownLatch folderPickerLatch;

    public boolean pickAndImportGameData() {
        folderPickerLatch = new CountDownLatch(1);
        folderPickerFinished = false;
        runOnUiThread(() -> {
            android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(intent, REQUEST_PICK_GAME_FOLDER);
        });
        try {
            if (!folderPickerLatch.await(5, TimeUnit.MINUTES)) {
                Log.e(TAG, "Timed out waiting for Android folder picker");
                return false;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        Uri uri = pickedGameFolder;
        return uri != null && importGameDataFromUri(uri.toString());
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PICK_GAME_FOLDER) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                pickedGameFolder = data.getData();
                try {
                    getContentResolver().takePersistableUriPermission(pickedGameFolder,
                            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (SecurityException e) {
                    Log.w(TAG, "Could not persist folder permission", e);
                }
            } else {
                pickedGameFolder = null;
            }
            folderPickerFinished = true;
            CountDownLatch latch = folderPickerLatch;
            if (latch != null) latch.countDown();
        }
    }

    public boolean importGameDataFromUri(String uriString) {
        DocumentFile selected = DocumentFile.fromTreeUri(this, Uri.parse(uriString));
        if (selected == null) {
            return false;
        }

        DocumentFile gameFolder = null;
        if ("bf1942".equalsIgnoreCase(selected.getName())) {
            gameFolder = selected;
        } else {
            DocumentFile mods = selected.findFile("Mods");
            if (mods != null) {
                gameFolder = mods.findFile("bf1942");
            }
            if (gameFolder == null) {
                gameFolder = selected.findFile("bf1942");
            }
        }

        if (gameFolder == null || !gameFolder.isDirectory()) {
            Log.e(TAG, "Selected folder does not contain Mods/bf1942");
            return false;
        }

        File destination = new File(getFilesDir(), "game_data/bf1942");
        ProgressDialog progress = new ProgressDialog(this);
        progress.setMessage("Copying Battlefield 1942 files to the app...");
        progress.setIndeterminate(true);
        progress.setCancelable(false);

        CountDownLatch shown = new CountDownLatch(1);
        runOnUiThread(() -> {
            progress.show();
            shown.countDown();
        });
        try {
            shown.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        boolean copied = false;
        try {
            deleteRecursively(destination);
            copied = copyDocumentTree(gameFolder, destination);
        } catch (Exception e) {
            Log.e(TAG, "Game data import failed", e);
        } finally {
            runOnUiThread(() -> {
                if (progress.isShowing()) {
                    progress.dismiss();
                }
            });
        }

        return copied && new File(destination, "Archives/standardMesh.rfa").isFile();
    }

    private boolean copyDocumentTree(DocumentFile source, File destination) throws IOException {
        if (source.isDirectory()) {
            if (!destination.exists() && !destination.mkdirs()) {
                throw new IOException("Cannot create " + destination);
            }
            for (DocumentFile child : source.listFiles()) {
                File childDestination = new File(destination, child.getName() == null ? "unnamed" : child.getName());
                if (!copyDocumentTree(child, childDestination)) {
                    return false;
                }
            }
            return true;
        }

        if (!source.isFile()) {
            return false;
        }
        File parent = destination.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Cannot create " + parent);
        }
        try (InputStream input = getContentResolver().openInputStream(source.getUri());
             FileOutputStream output = new FileOutputStream(destination)) {
            if (input == null) {
                throw new IOException("Cannot open " + source.getUri());
            }
            byte[] buffer = new byte[1024 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
        }
        return true;
    }

    private void deleteRecursively(File file) {
        if (!file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        if (!file.delete()) {
            Log.w(TAG, "Could not delete old import file: " + file);
        }
    }
}
