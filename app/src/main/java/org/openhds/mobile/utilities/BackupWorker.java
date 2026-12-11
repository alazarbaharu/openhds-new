package org.openhds.mobile.utilities;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/** The automatic backup, run by WorkManager about twice a day. */
public class BackupWorker extends Worker {

	public BackupWorker(@NonNull Context context, @NonNull WorkerParameters params) {
		super(context, params);
	}

	@NonNull
	@Override
	public Result doWork() {
		if (Backup.password(getApplicationContext()) == null) {
			return Result.success(); // no backup password set yet
		}
		try {
			Backup.run(getApplicationContext());
		} catch (Exception e) {
			Log.w("OpenHDS", "Automatic backup failed", e);
		}
		return Result.success();
	}
}
