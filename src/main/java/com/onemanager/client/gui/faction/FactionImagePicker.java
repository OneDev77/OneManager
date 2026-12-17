package com.onemanager.client.gui.faction;

import com.onemanager.OneManager;
import com.onemanager.faction.FactionLogoStorage;
import net.minecraft.client.Minecraft;
import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Opens an OS native file picker asynchronously on top of Minecraft without minimizing the game
 * (temporarily disables GLFW_AUTO_ICONIFY and uses LWJGL TinyFileDialogs in-process),
 * scales the selected image proportionally into a square PNG <= 64 KB, and returns it
 * on the Minecraft client thread.
 */
public final class FactionImagePicker {
    private static final AtomicBoolean PICKER_OPEN = new AtomicBoolean(false);

    private FactionImagePicker() {}

    public static void pickImageAsync(Consumer<byte[]> onSuccess, Consumer<String> onError) {
        if (!PICKER_OPEN.compareAndSet(false, true)) {
            if (onError != null) {
                onError.accept("Окно выбора файла уже открыто.");
            }
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        long windowHandle = mc.getWindow() != null ? mc.getWindow().getWindow() : 0L;
        if (windowHandle != 0L) {
            try {
                // Prevent fullscreen / borderless Minecraft from auto-minimizing when file dialog takes focus
                GLFW.glfwSetWindowAttrib(windowHandle, GLFW.GLFW_AUTO_ICONIFY, GLFW.GLFW_FALSE);
            } catch (Throwable ignored) {
            }
        }

        CompletableFuture.runAsync(() -> {
            try {
                Path selected = openOsFileDialog();
                if (selected == null) {
                    return;
                }
                byte[] pngBytes = processImageFile(selected);
                mc.execute(() -> {
                    if (onSuccess != null) {
                        onSuccess.accept(pngBytes);
                    }
                });
            } catch (Exception e) {
                OneManager.LOGGER.error("Failed to pick/process faction logo image", e);
                String msg = e.getMessage() != null ? e.getMessage() : "Не удалось загрузить изображение";
                mc.execute(() -> {
                    if (onError != null) {
                        onError.accept(msg);
                    }
                });
            } finally {
                PICKER_OPEN.set(false);
                if (windowHandle != 0L) {
                    mc.execute(() -> {
                        try {
                            GLFW.glfwSetWindowAttrib(windowHandle, GLFW.GLFW_AUTO_ICONIFY, GLFW.GLFW_TRUE);
                            GLFW.glfwFocusWindow(windowHandle);
                        } catch (Throwable ignored) {
                        }
                    });
                }
            }
        });
    }

    public static byte[] processImageFile(Path file) throws Exception {
        if (file == null || !Files.isRegularFile(file)) {
            throw new IllegalArgumentException("Файл не найден.");
        }
        BufferedImage src = ImageIO.read(file.toFile());
        if (src == null || src.getWidth() <= 0 || src.getHeight() <= 0) {
            throw new IllegalArgumentException("Выбранный файл не является поддерживаемым изображением (PNG/JPG).");
        }

        int[] targetSizes = {128, 96, 64, 48};
        for (int size : targetSizes) {
            byte[] encoded = scaleSquarePng(src, size);
            if (encoded.length <= FactionLogoStorage.MAX_LOGO_BYTES) {
                return encoded;
            }
        }
        throw new IllegalArgumentException("Изображение слишком тяжёлое даже после сжатия (лимит 64 КБ).");
    }

    private static byte[] scaleSquarePng(BufferedImage src, int targetSize) throws Exception {
        int w = src.getWidth();
        int h = src.getHeight();
        double scale = Math.min((double) targetSize / w, (double) targetSize / h);
        int drawW = Math.max(1, (int) Math.round(w * scale));
        int drawH = Math.max(1, (int) Math.round(h * scale));
        int drawX = (targetSize - drawW) / 2;
        int drawY = (targetSize - drawH) / 2;

        BufferedImage out = new BufferedImage(targetSize, targetSize, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        if (w <= 64 && h <= 64) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        } else {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        }
        g.drawImage(src, drawX, drawY, drawW, drawH, null);
        g.dispose();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(out, "png", baos);
        return baos.toByteArray();
    }

    private static Path openOsFileDialog() throws Exception {
        // Prefer LWJGL TinyFileDialogs: native in-process dialog that opens cleanly on top without spawning a console
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer filters = stack.mallocPointer(3);
            filters.put(stack.UTF8("*.png"));
            filters.put(stack.UTF8("*.jpg"));
            filters.put(stack.UTF8("*.jpeg"));
            filters.flip();

            String selected = TinyFileDialogs.tinyfd_openFileDialog(
                    "Выберите символ фракции",
                    "",
                    filters,
                    "Изображения (*.png, *.jpg, *.jpeg)",
                    false
            );
            return (selected != null && !selected.isBlank()) ? Path.of(selected.trim()) : null;
        } catch (Throwable t) {
            OneManager.LOGGER.warn("TinyFileDialogs unavailable, falling back to OS file dialog", t);
        }

        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            String psScript = "Add-Type -AssemblyName System.Windows.Forms; "
                    + "$owner = New-Object System.Windows.Forms.Form; $owner.TopMost = $true; "
                    + "$dlg = New-Object System.Windows.Forms.OpenFileDialog; "
                    + "$dlg.Title = 'Выберите символ фракции'; "
                    + "$dlg.Filter = 'Изображения (*.png;*.jpg;*.jpeg)|*.png;*.jpg;*.jpeg|All files (*.*)|*.*'; "
                    + "if ($dlg.ShowDialog($owner) -eq [System.Windows.Forms.DialogResult]::OK) { Write-Output $dlg.FileName }; "
                    + "$owner.Dispose()";
            Process proc = new ProcessBuilder("powershell.exe", "-WindowStyle", "Hidden", "-NoProfile", "-STA", "-Command", psScript)
                    .redirectErrorStream(true)
                    .start();
            String output = readSinglePathLine(proc);
            proc.waitFor();
            return output != null ? Path.of(output) : null;
        } else if (os.contains("mac")) {
            Process proc = new ProcessBuilder("osascript", "-e", "POSIX path of (choose file of type {\"public.png\", \"public.jpeg\"} with prompt \"Выберите символ фракции\")")
                    .redirectErrorStream(true)
                    .start();
            String output = readSinglePathLine(proc);
            int code = proc.waitFor();
            return (code == 0 && output != null) ? Path.of(output) : null;
        } else {
            Process proc = new ProcessBuilder("zenity", "--file-selection", "--title=Выберите символ фракции", "--file-filter=Images | *.png *.jpg *.jpeg")
                    .redirectErrorStream(true)
                    .start();
            String output = readSinglePathLine(proc);
            int code = proc.waitFor();
            return (code == 0 && output != null) ? Path.of(output) : null;
        }
    }

    private static String readSinglePathLine(Process proc) throws Exception {
        String result = null;
        try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) {
                    result = trimmed;
                }
            }
        }
        return result;
    }
}
