package com.izzy2lost.psx2;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.MessageDigest;

/**
 * Checks a game image against the SHA-1 of the original
 * Marvel: Ultimate Alliance (PS2) disc dumps (Redump):
 *
 *   USA     SLUS-21374  2948825088 bytes  MD5 0fb65e2c3118026d76ab290cc05bc6a4
 *   Europe  SLES-54123  2939748352 bytes  MD5 e7df46fb47b5dc8626306702957d1f3f
 *
 * Only unmodified images of the original discs are accepted; corrupt,
 * trimmed, patched or wrong-revision images are rejected. A passing
 * verdict is cached per path+size so a verified file is never hashed
 * twice (ported from the Play!-based v1.0.x build).
 */
public final class RomVerifier
{
	/** SHA-1 of every accepted dump, one per region. */
	public static final String[] KNOWN_SHA1S = {
		"627f726a19c651f12217aec3fa8c6ebca7427a7f", // USA (SLUS-21374)
		"718480e19328d7597a1adbfea349c5eb827594b5", // Europe (SLES-54123)
	};

	/** Message shown when a file does not match any accepted dump. */
	public static final String REJECT_MESSAGE =
			"This file is NOT an original Marvel: Ultimate Alliance (PS2) disc.\n\n"
			+ "Accepted Redump dumps:\n\n"
			+ "USA (SLUS-21374):\n" + KNOWN_SHA1S[0] + "\n\n"
			+ "Europe (SLES-54123):\n" + KNOWN_SHA1S[1] + "\n\n"
			+ "Only unmodified dumps of the original discs can be played.";

	private static final String PREFS = "mua_verify";
	private static final String KEY_OK = "ok";

	/** Called from a background thread with human readable progress. */
	public interface Listener
	{
		/** @param percent 0..100, or -1 when the total size is unknown. */
		void onProgress(String message, int percent);
	}

	private RomVerifier() {}

	/** True when this exact file already passed verification (no hashing). */
	public static boolean isCached(Context ctx, String path)
	{
		if(path == null || path.length() == 0) return false;
		try
		{
			long size = sizeOf(ctx, path);
			String key = path + "|" + size;
			SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
			return key.equals(sp.getString(KEY_OK, null));
		}
		catch(Exception e)
		{
			return false;
		}
	}

	/** True when the image is an unmodified dump of the original disc. */
	public static boolean isOriginal(Context ctx, String path, Listener listener)
	{
		if(path == null || path.length() == 0) return false;
		try
		{
			long size = sizeOf(ctx, path);
			String key = path + "|" + size;
			SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);

			// Already proved good for this exact file: don't hash it again.
			if(key.equals(sp.getString(KEY_OK, null))) return true;

			InputStream in = openStream(ctx, path);
			if(in == null) return false;
			try
			{
				if(listener != null) listener.onProgress("Verifying original ROM…", -1);

				MessageDigest md = MessageDigest.getInstance("SHA-1");
				byte[] buf = new byte[1024 * 1024];
				long total = 0;
				long lastPublish = 0;
				int n;
				while((n = in.read(buf)) > 0)
				{
					md.update(buf, 0, n);
					total += n;
					if(listener != null && size > 0 && total - lastPublish >= 64L * 1024L * 1024L)
					{
						lastPublish = total;
						final int pct = (int)Math.min(100, total * 100 / size);
						listener.onProgress("Verifying original ROM… " + pct + "%", pct);
					}
				}

				String actual = toHex(md.digest());
				boolean match = false;
				for(String known : KNOWN_SHA1S)
				{
					if(known.equalsIgnoreCase(actual)) { match = true; break; }
				}
				if(!match)
				{
					// Logged so a rejection on a device can be diagnosed from logcat.
					android.util.Log.w("RomVerifier",
							"SHA-1 mismatch: " + actual + " for " + path);
					return false;
				}
				android.util.Log.d("RomVerifier", "SHA-1 OK: " + actual + " for " + path);
			}
			finally
			{
				try { in.close(); } catch(Exception ignored) {}
			}

			sp.edit().putString(KEY_OK, key).apply();
			return true;
		}
		catch(Exception e)
		{
			return false;
		}
	}

	/** Drops any cached verdict for this path. */
	public static void forget(Context ctx, String path)
	{
		if(path == null) return;
		try
		{
			SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
			for(String value : sp.getAll().keySet())
			{
				Object stored = sp.getAll().get(value);
				if(stored instanceof String && ((String)stored).startsWith(path + "|"))
				{
					sp.edit().remove(value).apply();
				}
			}
		}
		catch(Exception ignored) {}
	}

	/** Opens a game image for reading: content:// URIs and plain paths. */
	public static InputStream openStream(Context ctx, String path) throws Exception
	{
		if(path.startsWith("content://"))
		{
			return ctx.getContentResolver().openInputStream(Uri.parse(path));
		}
		return new FileInputStream(new File(path));
	}

	private static long sizeOf(Context ctx, String path)
	{
		try
		{
			if(path.startsWith("content://"))
			{
				ContentResolver resolver = ctx.getContentResolver();
				Cursor cursor = resolver.query(Uri.parse(path),
						new String[] { OpenableColumns.SIZE }, null, null, null);
				if(cursor != null)
				{
					try
					{
						if(cursor.moveToFirst() && !cursor.isNull(0)) return cursor.getLong(0);
					}
					finally
					{
						cursor.close();
					}
				}
				return -1;
			}
			return new File(path).length();
		}
		catch(Exception e)
		{
			return -1;
		}
	}

	private static String toHex(byte[] bytes)
	{
		StringBuilder sb = new StringBuilder(bytes.length * 2);
		for(byte b : bytes)
		{
			sb.append(Character.forDigit((b >> 4) & 0xF, 16));
			sb.append(Character.forDigit(b & 0xF, 16));
		}
		return sb.toString();
	}
}
