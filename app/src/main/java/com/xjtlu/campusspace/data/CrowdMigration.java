package com.xjtlu.campusspace.data;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;
import java.util.Locale;

/** Adds local crowd feedback; prior catalogues, accounts, notes and images remain untouched. */
public final class CrowdMigration {
    private CrowdMigration() { }

    public static final String TABLE_DDL = "CREATE TABLE IF NOT EXISTS `crowd_reports` (`id` TEXT NOT NULL, `space_id` TEXT NOT NULL, `author_id` TEXT NOT NULL, `level` TEXT NOT NULL, `created_at` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`space_id`) REFERENCES `spaces`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`author_id`) REFERENCES `users`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)";
    public static final String[] INDEX_DDL = {
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_crowd_reports_author_id_space_id` ON `crowd_reports` (`author_id`, `space_id`)",
            "CREATE INDEX IF NOT EXISTS `index_crowd_reports_space_id_created_at` ON `crowd_reports` (`space_id`, `created_at`)"
    };

    public static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL(TABLE_DDL);
            for (String sql : INDEX_DDL) db.execSQL(sql);
            installTriggers(db);
        }
    };

    public static void installTriggers(SupportSQLiteDatabase db) {
        // strftime's seconds and fractional milliseconds use the actual SQLite wall clock.
        String now = "(CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER))";
        String invalid = "length(trim(NEW.id)) = 0 OR NEW.level NOT IN ('LOW','MEDIUM','HIGH')"
                + " OR NEW.created_at <= 0 OR NEW.created_at > " + now
                + " OR NOT EXISTS (SELECT 1 FROM users u WHERE u.id = NEW.author_id"
                + " AND u.username IS NOT NULL AND length(trim(u.username)) > 0)";
        for (String operation : new String[]{"INSERT", "UPDATE"}) {
            db.execSQL("CREATE TRIGGER IF NOT EXISTS guard_crowd_reports_values_" + operation.toLowerCase(Locale.ROOT)
                    + " BEFORE " + operation + " ON crowd_reports WHEN " + invalid
                    + " BEGIN SELECT RAISE(ABORT, 'Invalid local crowd report'); END");
        }
        db.execSQL("CREATE TRIGGER IF NOT EXISTS guard_crowd_reports_owner BEFORE UPDATE ON crowd_reports"
                + " WHEN OLD.author_id != NEW.author_id OR OLD.space_id != NEW.space_id"
                + " BEGIN SELECT RAISE(ABORT, 'Crowd report ownership cannot change'); END");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS guard_users_crowd_author BEFORE UPDATE ON users"
                + " WHEN (NEW.username IS NULL OR length(trim(NEW.username)) = 0)"
                + " AND EXISTS (SELECT 1 FROM crowd_reports c WHERE c.author_id = NEW.id)"
                + " BEGIN SELECT RAISE(ABORT, 'Crowd reports require a registered author'); END");
    }
}
