package br.com.ldz.tvldz;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BiConsumer;

/** Decodes only uncached thumbnails for the currently visible picker page. */
final class PhotoThumbnailLoader {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LruCache<File, Bitmap> cache = new LruCache<>(12);
    private Future<?> work;
    private int generation;

    void load(List<File> files, BiConsumer<Integer, Bitmap> ready) {
        cancel();
        int request = generation;
        List<Integer> missing = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            Bitmap bitmap = cache.get(files.get(i));
            if (bitmap == null) missing.add(i);
            else ready.accept(i, bitmap);
        }
        if (missing.isEmpty()) return;
        work = IO.submit(() -> {
            for (int index : missing) {
                if (Thread.currentThread().isInterrupted()) return;
                File file = files.get(index);
                try {
                    Bitmap bitmap = Photos.thumbnail(file, 400, 225);
                    main.post(() -> {
                        if (request != generation) return;
                        cache.put(file, bitmap);
                        ready.accept(index, bitmap);
                    });
                } catch (IOException | RuntimeException e) {
                    AppLog.w("Photo thumbnail: " + e.getMessage());
                }
            }
        });
    }

    void cancel() {
        generation++;
        if (work != null) work.cancel(true);
        work = null;
    }
}
