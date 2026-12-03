package com.xjtlu.campusspace.data;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;
import java.util.Locale;

/** Adds local personal plans without replacing any existing account or campus data. */
public final class PlanMigration {
    private PlanMigration() { }

    public static final String TABLE_DDL = "CREATE TABLE IF NOT EXISTS `planned_activities` (`id` TEXT NOT NULL, `owner_id` TEXT NOT NULL, `space_id` TEXT, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, `location_text` TEXT NOT NULL, `starts_at` INTEGER NOT NULL, `ends_at` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`owner_id`) REFERENCES `users`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`space_id`) REFERENCES `spaces`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT)";
    public static final String[] INDEX_DDL = {
            "CREATE INDEX IF NOT EXISTS `index_planned_activities_owner_id_starts_at_ends_at` ON `planned_activities` (`owner_id`, `starts_at`, `ends_at`)",
            "CREATE INDEX IF NOT EXISTS `index_planned_activities_space_id_starts_at_ends_at` ON `planned_activities` (`space_id`, `starts_at`, `ends_at`)"
    };

    public static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL(TABLE_DDL);
            for (String sql : INDEX_DDL) db.execSQL(sql);
            installTriggers(db);
        }
    };

    public static final Migration MIGRATION_6_7 = new Migration(6, 7) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE planned_activities ADD COLUMN course_type TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE planned_activities ADD COLUMN repeat_weeks INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE planned_activities ADD COLUMN repeat_until INTEGER NOT NULL DEFAULT 0");
            installRecurrenceTriggers(db);
        }
    };

    public static void installRecurrenceTriggers(SupportSQLiteDatabase db) {
        String invalid = "NEW.course_type NOT IN ('','LECTURE','LAB','TUTORIAL','SEMINAR','OTHER')"
                + " OR NEW.repeat_weeks NOT IN (0,1,2)"
                + " OR (NEW.kind != 'CLASS' AND (NEW.course_type != '' OR NEW.repeat_weeks != 0))"
                + " OR (NEW.repeat_until != 0 AND (NEW.repeat_weeks = 0 OR NEW.repeat_until <= NEW.starts_at))";
        for (String operation : new String[]{"INSERT", "UPDATE"}) {
            db.execSQL("CREATE TRIGGER IF NOT EXISTS guard_planned_activities_recurrence_"
                    + operation.toLowerCase(Locale.ROOT) + " BEFORE " + operation + " ON planned_activities WHEN "
                    + invalid + " BEGIN SELECT RAISE(ABORT, 'Invalid course recurrence'); END");
        }
    }

    public static void installTriggers(SupportSQLiteDatabase db) {
        String now = "(CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER))";
        String day = "date(NEW.starts_at / 1000,'unixepoch','+8 hours')";
        String lastDay = "date((NEW.ends_at - 1) / 1000,'unixepoch','+8 hours')";
        String invalid = "length(trim(NEW.id)) = 0 OR NEW.kind NOT IN ('CLASS','STUDY')"
                + " OR length(trim(NEW.title)) = 0 OR length(NEW.title) > 120 OR length(NEW.location_text) > 200"
                + " OR NEW.starts_at <= 0 OR NEW.ends_at <= NEW.starts_at"
                + " OR " + day + " IS NULL OR " + day + " IS NOT " + lastDay
                + " OR NEW.created_at <= 0 OR NEW.updated_at < NEW.created_at OR NEW.updated_at > " + now
                + " OR NOT EXISTS (SELECT 1 FROM users u WHERE u.id = NEW.owner_id AND u.username IS NOT NULL AND length(trim(u.username)) > 0)"
                + " OR (NEW.kind = 'STUDY' AND NEW.space_id IS NULL AND NEW.location_text != '待选教室')"
                + " OR (NEW.kind = 'STUDY' AND NEW.space_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM spaces s WHERE s.id = NEW.space_id AND (s.type = 'CLASSROOM' OR s.sub_type = 'DISCUSSION_AREA')))";
        for (String operation : new String[]{"INSERT", "UPDATE"}) {
            String name = operation.toLowerCase(Locale.ROOT);
            db.execSQL("CREATE TRIGGER IF NOT EXISTS guard_planned_activities_values_" + name
                    + " BEFORE " + operation + " ON planned_activities WHEN " + invalid
                    + " BEGIN SELECT RAISE(ABORT, 'Invalid personal plan'); END");
            db.execSQL("CREATE TRIGGER IF NOT EXISTS guard_planned_activities_conflict_" + name
                    + " BEFORE " + operation + " ON planned_activities WHEN EXISTS (SELECT 1 FROM planned_activities p"
                    + " WHERE p.owner_id = NEW.owner_id AND p.id != NEW.id AND p.starts_at < NEW.ends_at AND p.ends_at > NEW.starts_at)"
                    + " BEGIN SELECT RAISE(ABORT, 'Personal plans overlap'); END");
        }
        db.execSQL("CREATE TRIGGER IF NOT EXISTS guard_planned_activities_owner BEFORE UPDATE ON planned_activities"
                + " WHEN OLD.id != NEW.id OR OLD.owner_id != NEW.owner_id OR OLD.created_at != NEW.created_at"
                + " BEGIN SELECT RAISE(ABORT, 'Plan identity and owner cannot change'); END");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS guard_users_plan_owner BEFORE UPDATE ON users"
                + " WHEN (NEW.username IS NULL OR length(trim(NEW.username)) = 0)"
                + " AND EXISTS (SELECT 1 FROM planned_activities p WHERE p.owner_id = NEW.id)"
                + " BEGIN SELECT RAISE(ABORT, 'Personal plans require a registered owner'); END");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS guard_spaces_study_plan_type BEFORE UPDATE ON spaces"
                + " WHEN NEW.type != 'CLASSROOM' AND NEW.sub_type != 'DISCUSSION_AREA'"
                + " AND EXISTS (SELECT 1 FROM planned_activities p WHERE p.kind = 'STUDY' AND p.space_id = NEW.id)"
                + " BEGIN SELECT RAISE(ABORT, 'Study plans require a classroom'); END");
    }
}
