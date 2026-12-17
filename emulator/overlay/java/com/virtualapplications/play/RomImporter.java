package com.virtualapplications.play;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Pulls the game image out of a .zip archive so that a zipped ROM can be
 * used just like a plain .iso. The archive itself is never stored: it is
 * read straight from the picked document and only the image inside is kept.
 */
public final class RomImporter
{
	/** Anything smaller is not a PS2 disc image. */
	public static final long MIN_IMAGE_BYTES = 500L * 1024L * 1024L;

	/** Called from a background thread with human readable progress. */
	public interface Progress
	{
		void onProgress(String message);
	}

	private RomImporter() {}

	public static boolean isZipName(String name)
	{
		return name != null && name.toLowerCase(Locale.ROOT).endsWith(".zip");
	}

	/**
	 * Extracts the first disc image found in the archive into the app's own
	 * storage. Returns the extracted file, or null when nothing usable was
	 * found (the partial file is removed in that case).
	 */
	public static File extract(Context ctx, Uri zipUri, Progress progress)
	{
		File out = null;
		ZipInputStream zin = null;
		try
		{
			InputStream raw = ctx.getContentResolver().openInputStream(zipUri);
			if(raw == null) return null;
			zin = new ZipInputStream(raw);

			ZipEntry pick = null;
			ZipEntry entry;
			while((entry = zin.getNextEntry()) != null)
			{
				if(entry.isDirectory())
				{
					zin.closeEntry();
					continue;
				}
				String base = baseName(entry.getName());
				long size = entry.getSize();
				if(hasGameExt(base) && (size < 0 || size >= MIN_IMAGE_BYTES))
				{
					pick = entry;
					break;
				}
				zin.closeEntry();
			}
			if(pick == null) return null;

			String base = baseName(pick.getName());
			File dir = ctx.getExternalFilesDir(null);
			if(dir == null) dir = ctx.getFilesDir();
			out = new File(dir, sanitize(base));
			if(out.exists() && !out.delete()) return null;

			final long expected = pick.getSize();
			if(progress != null) progress.onProgress("Extracting " + base + "\u2026");

			OutputStream os = new FileOutputStream(out);
			try
			{
				byte[] buf = new byte[1024 * 1024];
				long total = 0;
				long lastPublish = 0;
				int n;
				while((n = zin.read(buf)) > 0)
				{
					os.write(buf, 0, n);
					total += n;
					if(progress != null && expected > 0 && total - lastPublish >= 8L * 1024L * 1024L)
					{
						lastPublish = total;
						final int pct = (int)Math.min(100, total * 100 / expected);
						progress.onProgress("Extracting\u2026 " + pct + "%");
					}
				}
			}
			finally
			{
				try { os.close(); } catch(Exception ignored) {}
			}

			if(out.length() < MIN_IMAGE_BYTES)
			{
				out.delete();
				return null;
			}
			return out;
		}
		catch(Exception e)
		{
			if(out != null) out.delete();
			return null;
		}
		finally
		{
			if(zin != null)
			{
				try { zin.close(); } catch(Exception ignored) {}
			}
		}
	}

	private static boolean hasGameExt(String name)
	{
		String l = name.toLowerCase(Locale.ROOT);
		return l.endsWith(".iso") || l.endsWith(".bin") || l.endsWith(".chd")
				|| l.endsWith(".cso") || l.endsWith(".img") || l.endsWith(".isz");
	}

	private static String baseName(String path)
	{
		int i = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
		return i >= 0 ? path.substring(i + 1) : path;
	}

	private static String sanitize(String name)
	{
		name = name.replace('/', '_').replace('\\', '_').trim();
		return name.isEmpty() ? "rom.iso" : name;
	}
}
