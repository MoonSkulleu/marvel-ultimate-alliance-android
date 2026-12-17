package com.virtualapplications.play;

import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.os.AsyncTask;
import android.os.Handler;
import android.os.Looper;

public class VirtualMachineManager
{
	public interface OnGameLaunchCompleteListener
	{
		void onComplete();
	}

	/**
	 * Result of the most recent launch. True only after the emulator
	 * activity has actually been started, so the caller can tell a
	 * successful boot apart from a rejected ROM.
	 */
	public static volatile boolean lastLaunchSucceeded = false;

	private static final class GameLauncher extends AsyncTask<Void, Void, Void>
	{
		private ProgressDialog progDialog;
		final Context _ctx;
		final String _bootablePath;
		final OnGameLaunchCompleteListener _completeListener;
		Exception _exception;
		boolean _verifyFailed;

		public GameLauncher(Context ctx, String bootablePath, OnGameLaunchCompleteListener completeListener)
		{
			_ctx = ctx;
			_bootablePath = bootablePath;
			_completeListener = completeListener;
		}

		protected void onPreExecute()
		{
			lastLaunchSucceeded = false;
			progDialog = ProgressDialog.show(_ctx,
					_ctx.getString(R.string.launch_game),
					_ctx.getString(R.string.launch_game_msg), true);
		}

		@Override
		protected Void doInBackground(Void... params)
		{
			try
			{
				// Homebrew ELFs are not disc images, so they are not checked.
				boolean isExecutable = BootablesInterop.IsBootableExecutablePath(_bootablePath);
				if(!isExecutable)
				{
					boolean original = RomVerifier.isOriginal(_ctx, _bootablePath, this::publishMessage);
					if(!original)
					{
						_verifyFailed = true;
						_exception = new Exception(_ctx.getString(R.string.verify_failed_msg));
						return null;
					}
				}

				if(isExecutable)
				{
					NativeInterop.loadElf(_bootablePath);
				}
				else
				{
					NativeInterop.bootDiskImage(_bootablePath);
				}
				Intent intent = new Intent(_ctx, EmulatorActivity.class);
				_ctx.startActivity(intent);
				lastLaunchSucceeded = true;
			}
			catch(Exception e)
			{
				_exception = e;
			}
			return null;
		}

		/** Progress comes from a background thread; dialogs live on the UI thread. */
		private void publishMessage(final String message)
		{
			if(progDialog == null) return;
			new Handler(Looper.getMainLooper()).post(() -> {
				try
				{
					progDialog.setMessage(message);
				}
				catch(Exception ignored) {}
			});
		}

		@Override
		protected void onPostExecute(Void result)
		{
			if(progDialog != null && progDialog.isShowing())
			{
				try
				{
					progDialog.dismiss();
				}
				catch(final Exception e)
				{
					//We really don't care if we get an exception while dismissing
				}
			}
			if(_exception != null)
			{
				String title = _verifyFailed
						? _ctx.getString(R.string.verify_failed_title)
						: "Error";
				displaySimpleMessage(title, _exception.getMessage());
			}
			else
			{
				if(_completeListener != null)
				{
					_completeListener.onComplete();
				}
			}
		}

		private void displaySimpleMessage(String title, String message)
		{
			new AlertDialog.Builder(_ctx)
					.setTitle(title)
					.setMessage(message)
					.setPositiveButton(android.R.string.ok, null)
					.setOnDismissListener(dialogInterface -> {
						if(_completeListener != null)
						{
							_completeListener.onComplete();
						}
					})
					.create()
					.show();
		}
	}

	public static void launchGame(Context ctx, String bootablePath, OnGameLaunchCompleteListener completeListener)
	{
		GameLauncher launcher = new GameLauncher(ctx, bootablePath, completeListener);
		launcher.execute();
	}
}
