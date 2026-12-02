package org.libsdl.app;

import android.app.ProgressDialog;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import java.io.FileInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.io.RandomAccessFile;

import net.sf.sevenzipjbinding.ExtractAskMode;
import net.sf.sevenzipjbinding.ExtractOperationResult;
import net.sf.sevenzipjbinding.IArchiveExtractCallback;
import net.sf.sevenzipjbinding.IArchiveOpenCallback;
import net.sf.sevenzipjbinding.IInArchive;
import net.sf.sevenzipjbinding.ISequentialOutStream;
import net.sf.sevenzipjbinding.PropID;
import net.sf.sevenzipjbinding.SevenZip;
import net.sf.sevenzipjbinding.SevenZipException;
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream;

public class BF1942Activity extends SDLActivity {
    private static final String TAG = "BF1942Activity";
    private static final int REQUEST_PICK_GAME_ARCHIVE = 1942;
    private static volatile boolean pickerLaunched;
    private static volatile boolean importInProgress;
    private static volatile boolean gameDataReady;
    private boolean sdlResumeCalled;
    private boolean activityResumed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        File diagnosticFile = new File(getFilesDir(), "bf1942-import-diagnostic.txt");
        String previousDiagnostic = readDiagnosticFile(diagnosticFile);
        Thread.UncaughtExceptionHandler previousHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            recordDiagnostic("UNCAUGHT " + error.getClass().getName() + ": " + error.getMessage());
            if (previousHandler != null) previousHandler.uncaughtException(thread, error);
        });
        recordDiagnostic("SESSION_START");
        // Install assets before SDLActivity starts the native SDL thread.
        copyBundledAssets("engine_assets", new File(getFilesDir(), "assets"));
        super.onCreate(savedInstanceState);
        if (previousDiagnostic != null && previousDiagnostic.contains("SESSION_START")
                && !previousDiagnostic.trim().endsWith("SESSION_END")) {
            runOnUiThread(() -> new AlertDialog.Builder(this)
                    .setTitle("Диагностика предыдущего вылета")
                    .setMessage(previousDiagnostic.length() > 10000
                            ? previousDiagnostic.substring(previousDiagnostic.length() - 10000)
                            : previousDiagnostic)
                    .setPositiveButton("Копировать отчёт", (dialog, which) -> {
                        android.content.ClipboardManager clipboard =
                                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        if (clipboard != null) clipboard.setPrimaryClip(
                                android.content.ClipData.newPlainText("BF1942 crash log", previousDiagnostic));
                    })
                    .setNegativeButton("Закрыть", null)
                    .show());
        }
    }

    private synchronized void recordDiagnostic(String message) {
        String line = System.currentTimeMillis() + " pid=" + android.os.Process.myPid()
                + " activity=" + System.identityHashCode(this)
                + " thread=" + Thread.currentThread().getName()
                + " " + message + "\n";
        Log.i(TAG, line.trim());
        try (FileOutputStream output = new FileOutputStream(
                new File(getFilesDir(), "bf1942-import-diagnostic.txt"), true)) {
            output.write(line.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (IOException error) {
            Log.e(TAG, "Could not write diagnostic log", error);
        }
    }

    private String readDiagnosticFile(File file) {
        if (!file.isFile()) return null;
        try (InputStream input = new FileInputStream(file)) {
            byte[] data = new byte[(int) Math.min(file.length(), 20000)];
            int count = input.read(data);
            return count > 0 ? new String(data, 0, count, java.nio.charset.StandardCharsets.UTF_8) : null;
        } catch (IOException error) {
            Log.e(TAG, "Could not read previous diagnostic log", error);
            return null;
        }
    }

    @Override
    protected void onStart() {
        recordDiagnostic("LIFECYCLE onStart");
        super.onStart();
    }

    @Override
    protected void onResume() {
        recordDiagnostic("LIFECYCLE onResume");
        activityResumed = true;
        File marker = new File(getFilesDir(), "game_data/bf1942/Archives/standardMesh.rfa");
        if (gameDataReady || marker.isFile()) {
            gameDataReady = true;
            resumeSdlOnce();
            return;
        }
        // Hold SDL until game data is imported and verified.
        if (!pickerLaunched && !importInProgress) {
            launchGameArchivePicker();
        } else {
            recordDiagnostic("SDL_START_HELD pickerLaunched=" + pickerLaunched
                    + " importInProgress=" + importInProgress);
        }
    }

    private void resumeSdlOnce() {
        if (!sdlResumeCalled) {
            sdlResumeCalled = true;
            super.onResume();
        }
    }

    @Override
    protected void onPause() {
        recordDiagnostic("LIFECYCLE onPause");
        activityResumed = false;
        super.onPause();
        sdlResumeCalled = false;
    }

    @Override
    protected void onStop() {
        recordDiagnostic("LIFECYCLE onStop");
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        recordDiagnostic("LIFECYCLE onDestroy changingConfigurations=" + isChangingConfigurations());
        recordDiagnostic("SESSION_END");
        super.onDestroy();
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

    private void launchGameArchivePicker() {
        pickerLaunched = true;
        recordDiagnostic("PICKER_CALL build=pre-sdl-import-v1");
        try {
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.setType("*/*");
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            Intent chooser = Intent.createChooser(pick,
                    "Выберите ZIP-архив Battlefield 1942 через ZArchiver");
            recordDiagnostic("PICKER_LAUNCH_INTENT");
            startActivityForResult(chooser, REQUEST_PICK_GAME_ARCHIVE);
        } catch (Exception error) {
            pickerLaunched = false;
            Log.e(TAG, "Could not open archive picker", error);
            showPickerRetryDialog("Не удалось открыть выбор архива: "
                    + error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    private void showPickerRetryDialog(String message) {
        runOnUiThread(() -> new AlertDialog.Builder(this)
                .setTitle("Нужен архив Battlefield 1942")
                .setMessage(message)
                .setPositiveButton("Выбрать архив", (dialog, which) -> launchGameArchivePicker())
                .setNegativeButton("Выйти", (dialog, which) -> {
                    pickerLaunched = false;
                    finish();
                })
                .show());
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        recordDiagnostic("ACTIVITY_RESULT request=" + requestCode + " result=" + resultCode
                + " data=" + (data == null ? "null" : String.valueOf(data.getData())));
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_PICK_GAME_ARCHIVE) return;

        Uri archiveUri = resultCode == RESULT_OK && data != null ? data.getData() : null;
        if (archiveUri == null) {
            // Keep the startup gate closed until the user explicitly retries.
            pickerLaunched = true;
            showPickerRetryDialog("Архив не выбран. Выбери ZIP-файл Battlefield 1942, чтобы продолжить.");
            return;
        }
        if (importInProgress) {
            recordDiagnostic("IMPORT_DUPLICATE_RESULT_IGNORED");
            return;
        }
        importInProgress = true;
        recordDiagnostic("IMPORT_QUEUED uri=" + archiveUri);
        new Thread(() -> {
            boolean imported = importGameDataFromArchive(archiveUri);
            runOnUiThread(() -> {
                importInProgress = false;
                if (imported) {
                    gameDataReady = true;
                    pickerLaunched = false;
                    recordDiagnostic("GAME_DATA_READY import finished");
                    if (activityResumed) {
                        recordDiagnostic("GAME_DATA_READY starting SDL");
                        resumeSdlOnce();
                    } else {
                        recordDiagnostic("GAME_DATA_READY waiting for Android onResume");
                    }
                } else {
                    // Do not auto-open a second picker from the next onResume.
                    pickerLaunched = true;
                    showPickerRetryDialog("Импорт не завершён. Проверь свободное место и попробуй выбрать архив ещё раз.");
                }
            });
        }, "BF1942ArchiveImport").start();
    }

    private boolean importGameDataFromArchive(Uri archiveUri) {
        recordDiagnostic("IMPORT_START uri=" + archiveUri);
        recordDiagnostic("IMPORT_THREAD_CHECK mainThread=" + (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()));
        File base = getFilesDir();
        File staging = new File(base, "bf1942_import_tmp");
        File archiveCopy = new File(staging, "selected_game_archive.bin");
        File destination = new File(base, "game_data/bf1942");
        ProgressDialog[] progressHolder = new ProgressDialog[1];
        CountDownLatch shown = new CountDownLatch(1);
        runOnUiThread(() -> {
            recordDiagnostic("IMPORT_PROGRESS_SHOW_BEGIN");
            ProgressDialog progress = new ProgressDialog(this);
            progress.setMessage("Импорт и распаковка Battlefield 1942...");
            progress.setIndeterminate(true);
            progress.setCancelable(false);
            progressHolder[0] = progress;
            progress.show();
            recordDiagnostic("IMPORT_PROGRESS_SHOW_DONE");
            shown.countDown();
        });
        try {
            shown.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        String stage = "Подготовка временной папки";
        try {
            deleteRecursively(staging);
            if (!staging.mkdirs() && !staging.isDirectory()) {
                throw new IOException("Не удалось создать временную папку: " + staging.getAbsolutePath());
            }

            stage = "Копирование выбранного архива";
            recordDiagnostic("IMPORT_STAGE " + stage);
            recordDiagnostic("IMPORT_COPY_BEGIN");
            copyUriToFile(archiveUri, archiveCopy);
            recordDiagnostic("IMPORT_COPY_DONE bytes=" + archiveCopy.length());

            stage = "Распаковка архива";
            recordDiagnostic("IMPORT_STAGE " + stage + " bytes=" + archiveCopy.length());
            extractArchiveSafely(archiveCopy, staging);
            // The source archive lives inside staging. Remove it before moving
            // the extracted game root, which may itself be staging.
            if (archiveCopy.exists() && !archiveCopy.delete()) {
                throw new IOException("Не удалось удалить временную копию ZIP-архива: "
                        + archiveCopy.getAbsolutePath());
            }
            recordDiagnostic("IMPORT_ARCHIVE_TEMP_REMOVED");

            stage = "Поиск файлов Battlefield 1942";
            recordDiagnostic("IMPORT_STAGE " + stage);
            File gameFolder = findGameFolder(staging);
            if (gameFolder == null) {
                throw new IOException("Не найдены все обязательные архивы OpenField42, включая Archives/standardMesh.rfa "
                        + "Возможно, выбран не тот архив, архив распаковался не полностью "
                        + "или внутри него другая структура папок.");
            }

            stage = "Перенос файлов игры во внутреннюю память приложения";
            recordDiagnostic("IMPORT_STAGE " + stage);
            deleteRecursively(destination);
            File parent = destination.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw new IOException("Не удалось создать папку назначения: " + parent.getAbsolutePath());
            }
            if (!gameFolder.renameTo(destination)) {
                copyDirectory(gameFolder, destination);
            }
            deleteRecursively(staging);

            boolean valid = findGameFolder(destination) != null;
            if (!valid) {
                throw new IOException("Файлы перенесены, но контрольный файл Archives/standardMesh.rfa "
                        + "не найден в папке назначения: " + destination.getAbsolutePath());
            }
            recordDiagnostic("IMPORT_SUCCESS");
            recordDiagnostic("SESSION_END");
            Log.i(TAG, "Game data import completed");
            return true;
        } catch (Exception e) {
            String details = buildImportErrorDetails(stage, e, archiveCopy, staging);
            recordDiagnostic("IMPORT_EXCEPTION stage=" + stage + " error=" + e);
            Log.e(TAG, "Game archive import failed at stage: " + stage + "\n" + details, e);
            deleteRecursively(staging);
            showImportError(details);
            return false;
        } finally {
            runOnUiThread(() -> {
                ProgressDialog progress = progressHolder[0];
                if (progress != null && progress.isShowing()) progress.dismiss();
            });
        }
    }

    private String buildImportErrorDetails(String stage, Exception error, File archiveCopy, File extractedRoot) {
        StringBuilder report = new StringBuilder();
        report.append("Этап: ").append(stage).append("\n\n");
        report.append("Причина ошибки:\n");
        Throwable cause = error;
        int depth = 0;
        while (cause != null && depth < 8) {
            report.append(depth == 0 ? "" : " -> ");
            report.append(cause.getClass().getSimpleName());
            if (cause.getMessage() != null && !cause.getMessage().trim().isEmpty()) {
                report.append(": ").append(cause.getMessage());
            }
            report.append("\n");
            cause = cause.getCause();
            depth++;
        }

        report.append("\nАрхив: ").append(archiveCopy.getAbsolutePath()).append("\n");
        report.append("Размер скопированного архива: ")
                .append(archiveCopy.isFile() ? archiveCopy.length() : 0).append(" байт\n");
        report.append("\nЧто удалось распаковать (первые 35 путей):\n");
        int[] count = new int[] {0};
        appendExtractedPaths(extractedRoot, extractedRoot, report, count);
        if (count[0] == 0) report.append("(Файлы распаковки не обнаружены)\n");
        report.append("\nПолный стек ошибки записан в Android log.");
        return report.toString();
    }

    private void appendExtractedPaths(File root, File current, StringBuilder report, int[] count) {
        if (count[0] >= 35) return;
        File[] children = current.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (count[0] >= 35) break;
            if (child.getName().equals("selected_game_archive.bin")) continue;
            String relative = child.getAbsolutePath().substring(root.getAbsolutePath().length());
            report.append(relative).append(child.isDirectory() ? "/" : " (" + child.length() + " байт)").append("\n");
            count[0]++;
            if (child.isDirectory()) appendExtractedPaths(root, child, report, count);
        }
    }

    private void showImportError(String details) {
        CountDownLatch dismissed = new CountDownLatch(1);
        runOnUiThread(() -> {
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("Не удалось импортировать игру")
                    .setMessage(details)
                    .setPositiveButton("Закрыть", null)
                    .setNeutralButton("Копировать ошибку", (dialogInterface, which) -> {
                        android.content.ClipboardManager clipboard =
                                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        if (clipboard != null) {
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText(
                                    "Ошибка импорта Battlefield 1942", details));
                        }
                    })
                    .create();
            dialog.setOnDismissListener(dialogInterface -> dismissed.countDown());
            dialog.show();
        });
        // Wait so the native startup code cannot replace this with a generic error dialog.
        try {
            dismissed.await(10, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void copyUriToFile(Uri uri, File destination) throws IOException {
        try (InputStream input = getContentResolver().openInputStream(uri);
             FileOutputStream output = new FileOutputStream(destination)) {
            if (input == null) throw new IOException("Cannot open selected archive");
            byte[] buffer = new byte[128 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        }
    }

    private void extractArchiveSafely(File archiveFile, File root) throws Exception {
        RandomAccessFile randomAccessFile = new RandomAccessFile(archiveFile, "r");
        RandomAccessFileInStream inStream = new RandomAccessFileInStream(randomAccessFile);
        IInArchive archive = null;
        try {
            archive = SevenZip.openInArchive(null, inStream, new IArchiveOpenCallback() {
                @Override public void setTotal(Long files, Long bytes) { }
                @Override public void setCompleted(Long files, Long bytes) { }
            });
            if (archive == null) throw new IOException("Unsupported or damaged archive");
            archive.extract(null, false, new SafeArchiveExtractCallback(archive, root));
        } finally {
            if (archive != null) archive.close();
            inStream.close();
            randomAccessFile.close();
        }
    }

    private final class SafeArchiveExtractCallback implements IArchiveExtractCallback {
        private final IInArchive archive;
        private final File root;
        private final String rootPath;
        private FileOutputStream currentOutput;

        SafeArchiveExtractCallback(IInArchive archive, File root) throws IOException {
            this.archive = archive;
            this.root = root;
            this.rootPath = root.getCanonicalPath() + File.separator;
        }

        @Override
        public ISequentialOutStream getStream(int index, ExtractAskMode mode) throws SevenZipException {
            closeCurrentOutput();
            if (mode != ExtractAskMode.EXTRACT) return null;
            try {
                String relative = archive.getStringProperty(index, PropID.PATH);
                if (relative == null || relative.trim().isEmpty()) return null;
                relative = relative.replace('\\', '/');
                if (relative.startsWith("/") || relative.matches("^[A-Za-z]:.*")) {
                    throw new IOException("Unsafe archive path: " + relative);
                }
                File output = new File(root, relative);
                String canonical = output.getCanonicalPath();
                if (!canonical.startsWith(rootPath)) throw new IOException("Unsafe archive path: " + relative);
                boolean directory = Boolean.TRUE.equals(archive.getProperty(index, PropID.IS_FOLDER));
                if (directory) {
                    if (!output.mkdirs() && !output.isDirectory()) throw new IOException("Cannot create " + output);
                    return null;
                }
                File parent = output.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    throw new IOException("Cannot create " + parent);
                }
                currentOutput = new FileOutputStream(output);
                return data -> {
                    try {
                        currentOutput.write(data);
                        return data.length;
                    } catch (IOException e) {
                        throw new SevenZipException(e.toString());
                    }
                };
            } catch (Exception e) {
                throw new SevenZipException(e.toString());
            }
        }

        @Override public void prepareOperation(ExtractAskMode mode) { }

        @Override
        public void setOperationResult(ExtractOperationResult result) throws SevenZipException {
            closeCurrentOutput();
            if (result != ExtractOperationResult.OK) {
                throw new SevenZipException("Archive extraction failed: " + result);
            }
        }

        @Override public void setTotal(long total) { }
        @Override public void setCompleted(long complete) { }

        private void closeCurrentOutput() throws SevenZipException {
            if (currentOutput != null) {
                try {
                    currentOutput.close();
                } catch (IOException e) {
                    throw new SevenZipException(e.toString());
                } finally {
                    currentOutput = null;
                }
            }
        }
    }

    private File findGameFolder(File directory) {
        // Archives in repacks are not always named with identical letter case.
        // Search for the marker itself instead of assuming an exact folder spelling.
        File[] children = directory.listFiles();
        if (children == null) return null;

        File archivesDirectory = null;
        for (File child : children) {
            if (child.isDirectory() && child.getName().equalsIgnoreCase("Archives")) {
                archivesDirectory = child;
                break;
            }
        }
        if (archivesDirectory != null) {
            String[] requiredArchives = {
                    "standardMesh.rfa",
                    "StandardMesh_001.rfa",
                    "treeMesh.rfa",
                    "texture.rfa",
                    "texture_001.rfa"
            };
            File[] archiveFiles = archivesDirectory.listFiles();
            boolean complete = archiveFiles != null;
            if (complete) {
                for (String requiredName : requiredArchives) {
                    boolean found = false;
                    for (File archiveFile : archiveFiles) {
                        if (archiveFile.isFile()
                                && archiveFile.getName().equalsIgnoreCase(requiredName)) {
                            found = true;
                            break;
                        }
                    }
                    if (!found) {
                        complete = false;
                        break;
                    }
                }
            }
            // OpenField42 currently boots Market_Garden by default and mounts
            // this level archive from the same Archives tree.
            File defaultLevel = new File(archivesDirectory,
                    "bf1942/levels/Market_Garden.rfa");
            if (complete && defaultLevel.isFile()) return directory;
        }

        for (File child : children) {
            if (child.isDirectory()) {
                File found = findGameFolder(child);
                if (found != null) return found;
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
                try (InputStream input = new FileInputStream(child);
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
