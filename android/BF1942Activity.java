package org.libsdl.app;

import android.app.ProgressDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class BF1942Activity extends SDLActivity {
    private static final String TAG = "BF1942Activity";
    private static final int REQUEST_PICK_GAME_ZIP = 1942;
    private volatile Uri pickedGameZip;
    private CountDownLatch pickerLatch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Install assets before SDLActivity starts the native SDL thread.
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
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                }
            }
        } catch (IOException e) {
            Log.e(TAG, "Could not install bundled engine assets: " + assetPath, e);
        }
    }

    // Called from native startup. ZArchiver can provide a selected ZIP through ACTION_GET_CONTENT.
    public boolean pickAndImportGameData() {
        pickedGameZip = null;
        pickerLatch = new CountDownLatch(1);
        runOnUiThread(() -> {
            try {
                Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                pick.setType("application/zip");
                pick.addCategory(Intent.CATEGORY_OPENABLE);
                Intent chooser = Intent.createChooser(pick, "Выберите ZIP с файлами Battlefield 1942 (через ZArchiver)");
                startActivityForResult(chooser, REQUEST_PICK_GAME_ZIP);
            } catch (Exception firstError) {
                Log.w(TAG, "ZIP MIME picker failed; trying generic file picker", firstError);
                try {
                    Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                    pick.setType("*/*");
                    pick.addCategory(Intent.CATEGORY_OPENABLE);
                    startActivityForResult(Intent.createChooser(pick, "Выберите ZIP через ZArchiver"),
                            REQUEST_PICK_GAME_ZIP);
                } catch (Exception secondError) {
                    Log.e(TAG, "No app can handle file selection", secondError);
                    CountDownLatch latch = pickerLatch;
                    if (latch != null) latch.countDown();
                }
            }
        });

        try {
            if (!pickerLatch.await(5, TimeUnit.MINUTES)) {
                Log.e(TAG, "Timed out waiting for ZIP selection");
                return false;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }

        Uri uri = pickedGameZip;
        return uri != null && importGameDataFromZip(uri);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PICK_GAME_ZIP) {
            if (resultCode == RESULT_OK && data != null) pickedGameZip = data.getData();
            else pickedGameZip = null;
            CountDownLatch latch = pickerLatch;
            if (latch != null) latch.countDown();
        }
    }

    private boolean importGameDataFromZip(Uri zipUri) {
        File base = getFilesDir();
        File staging = new File(base, "bf1942_import_tmp");
        File destination = new File(base, "game_data/bf1942");
        ProgressDialog progress = new ProgressDialog(this);
        progress.setMessage("Распаковка файлов Battlefield 1942...");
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

        try {
            deleteRecursively(staging);
            if (!staging.mkdirs() && !staging.isDirectory()) {
                throw new IOException("Cannot create temporary import directory");
            }
            extractZipSafely(zipUri, staging);

            File gameFolder = findGameFolder(staging);
            if (gameFolder == null) {
                throw new IOException("ZIP does not contain Archives/standardMesh.rfa");
            }

            deleteRecursively(destination);
            File parent = destination.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw new IOException("Cannot create " + parent);
            }
            copyDirectory(gameFolder, destination);
            deleteRecursively(staging);

            boolean valid = new File(destination, "Archives/standardMesh.rfa").isFile();
            Log.i(TAG, "Game data import " + (valid ? "completed" : "failed"));
            return valid;
        } catch (Exception e) {
            Log.e(TAG, "Game data ZIP import failed", e);
            deleteRecursively(staging);
            return false;
        } finally {
            runOnUiThread(() -> {
                if (progress.isShowing()) progress.dismiss();
            });
        }
    }

    private void extractZipSafely(Uri zipUri, File root) throws IOException {
        String rootPath = root.getCanonicalPath() + File.separator;
        try (InputStream raw = getContentResolver().openInputStream(zipUri)) {
            if (raw == null) throw new IOException("Cannot open selected ZIP");
            try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(raw))) {
                ZipEntry entry;
                byte[] buffer = new byte[64 * 1024];
                while ((entry = zip.getNextEntry()) != null) {
                    String name = entry.getName().replace('\\\\', '/');
                    if (name.startsWith("/") || name.contains("../")) {
                        throw new IOException("Unsafe ZIP entry: " + name);
                    }
                    File out = new File(root, name);
                    String outPath = out.getCanonicalPath();
                    if (!outPath.startsWith(rootPath)) throw new IOException("Unsafe ZIP entry: " + name);
                    if (entry.isDirectory()) {
                        if (!out.mkdirs() && !out.isDirectory()) throw new IOException("Cannot create " + out);
                    } else {
                        File parent = out.getParentFile();
                        if (parent != null && !parent.exists() && !parent.mkdirs()) {
                            throw new IOException("Cannot create " + parent);
                        }
                        try (FileOutputStream stream = new FileOutputStream(out)) {
                            int count;
                            while ((count = zip.read(buffer)) != -1) stream.write(buffer, 0, count);
                        }
                    }
                    zip.closeEntry();
                }
            }
        }
    }

    private File findGameFolder(File directory) {
        File marker = new File(directory, "Archives/standardMesh.rfa");
        if (marker.isFile()) return directory;
        File[] children = directory.listFiles();
        if (children != null) {
            for (File child : children) {
                if (child.isDirectory()) {
                    File found = findGameFolder(child);
                    if (found != null) return found;
                }
            }
        }
        return null;
    }

    private void copyDirectory(File source, File destination) throws IOException {
        if (!destination.exists() && !destination.mkdirs()) throw new IOException("Cannot create " + destination);
        File[] children = source.listFiles();
        if (children == null) throw new IOException("Cannot read " + source);
        for (File child : children) {
            File target = new File(destination, child.getName());
            if (child.isDirectory()) copyDirectory(child, target);
            else {
                try (InputStream input = new java.io.FileInputStream(child);
                     FileOutputStream output = new FileOutputStream(target)) {
                    byte[] buffer = new byte[64 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                }
            }
        }
    }

    private void deleteRecursively(File file) {
        if (!file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteRecursively(child);
        }
        if (!file.delete()) Log.w(TAG, "Could not delete old import file: " + file);
    }
}
