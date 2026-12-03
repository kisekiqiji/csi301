package com.xjtlu.campusspace.data;

import android.content.Context;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.data.entity.Facility;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.data.store.Rows;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.*;

/** Converts bundled demo templates into dated, normalized rows without replacing user data. */
public final class SeedLoader {
    public static final String TIMETABLE = "DEMO_TIMETABLE", BOOKING = "DEMO_BOOKING";
    private SeedLoader() { }

    /** 演示拨表后重新生成演示纸条的时间，只替换 SEED-AUTHOR，不触碰用户自己的纸条。 */
    public static void rebuildDemoNotes(Context context, AppDatabase db) {
        try {
            JSONObject seed = new JSONObject(read(context, "seed.json"));
            db.runInTransaction(() -> {
                try {
                    Map<String, Rows.Equipment> equipment = new HashMap<>();
                    for (Rows.Equipment row : db.dao().equipment()) equipment.put(row.id, row);
                    List<Rows.User> authors = new ArrayList<>();
                    db.dao().deleteSeedNotes();
                    List<Rows.Note> notes = new ArrayList<>();
                    long now = TimeProvider.now();
                    for (JSONObject item : items(seed, "notes")) {
                        String target = item.getString("targetId");
                        Rows.Equipment device = equipment.get(target);
                        Rows.User author = new Rows.User();
                        author.id = "SEED-AUTHOR-" + item.getString("id");
                        author.displayName = item.optString("nickname", "匿名同学");
                        authors.add(author);
                        Rows.Note note = new Rows.Note();
                        note.id = item.getString("id");
                        note.authorId = author.id;
                        note.spaceId = device == null ? target : device.spaceId;
                        note.equipmentId = device == null ? null : target;
                        note.type = item.getString("category");
                        note.body = item.getString("content");
                        note.status = "VISIBLE";
                        note.createdAt = now - item.optLong("createdAtMinutesAgo", 60) * 60_000L;
                        notes.add(note);
                    }
                    db.dao().insertUsersIgnore(authors);
                    db.dao().insertNotes(notes);
                } catch (Exception e) {
                    throw new IllegalStateException("重建演示纸条失败", e);
                }
            });
        } catch (Exception e) {
            throw new IllegalStateException("读取本地演示纸条失败", e);
        }
    }

    public static final class SeededCatalog {
        final JSONArray buildings;
        final Set<String> printerIds;
        final Set<String> bookingResourceIds;
        final Set<String> documentedClassroomBuildings;
        final Set<String> documentedClassroomIds;
        final Map<String, Space.TableSeating> tableSeating;
        final Map<String, Integer> minimumOccupancy;

        SeededCatalog(JSONArray buildings, Set<String> printerIds, Set<String> bookingResourceIds,
                      Set<String> documentedClassroomBuildings, Set<String> documentedClassroomIds,
                      Map<String, Space.TableSeating> tableSeating, Map<String, Integer> minimumOccupancy) {
            this.buildings = buildings;
            this.printerIds = printerIds;
            this.bookingResourceIds = bookingResourceIds;
            this.documentedClassroomBuildings = documentedClassroomBuildings;
            this.documentedClassroomIds = documentedClassroomIds;
            this.tableSeating = tableSeating;
            this.minimumOccupancy = minimumOccupancy;
        }
    }

    public static SeededCatalog seedIfNeeded(Context context, AppDatabase db) {
        try {
            JSONObject seed = new JSONObject(read(context, "seed.json"));
            JSONObject directory = new JSONObject(read(context, "catalog.json"));
            JSONArray catalog = directory.getJSONArray("buildings");
            List<JSONObject> tableAreas = items(directory, "publicTableAreas");
            Map<String, Space.TableSeating> tableSeating = new LinkedHashMap<>();
            for (JSONObject item : tableAreas) {
                tableSeating.put(item.getString("id"), new Space.TableSeating(
                        item.getInt("tableCount"), item.getInt("seatsPerTable")));
            }
            Map<String, JSONObject> printers = new LinkedHashMap<>();
            for (JSONObject item : items(seed, "facilities")) {
                String type = item.getString("type");
                if (Facility.TYPE_PRINTER.equals(type)) printers.put(item.getString("id"), item);
            }
            JSONArray classroomBuildings = seed.getJSONObject("meta").getJSONArray("documentedClassroomBuildings");
            Set<String> documentedBuildings = new LinkedHashSet<>();
            for (int i = 0; i < classroomBuildings.length(); i++) documentedBuildings.add(classroomBuildings.getString(i));
            Map<String, JSONObject> documentedClassrooms = new LinkedHashMap<>();
            for (JSONObject room : items(seed, "rooms")) {
                if (documentedBuildings.contains(room.getString("building"))) {
                    documentedClassrooms.put(room.getString("id"), room);
                }
            }
            BookingSeed bookings = new BookingSeed();
            bookings.add(items(seed, "discussionRooms"), "DISCUSSION_ROOM", "DISCUSSION_ROOM");
            bookings.add(items(seed, "quietPods"), "QUIET_POD", "QUIET_POD");
            bookings.add(items(seed, "discussionAreas"), "DISCUSSION_AREA", Space.TYPE_BOOKABLE_DISCUSSION_AREA);
            db.runInTransaction(() -> {
                try {
                    supplementCatalog(db, catalog); ensureSources(db);
                    boolean firstLoad = db.dao().countSpaces() == 0;
                    if (firstLoad) insertMasterData(db, seed);
                    else {
                        supplementPrinters(db, printers);
                        updateDocumentedClassrooms(db.dao(), documentedBuildings, documentedClassrooms);
                    }
                    supplementTableAreas(db.dao(), tableAreas, tableSeating);
                    supplementBookings(db.dao(), bookings);
                    if (firstLoad) insertSeedNotes(db, seed);
                    refreshDemoIfNeeded(db, seed);
                } catch (Exception e) { throw new IllegalStateException("初始化校园数据失败", e); }
            });
            return new SeededCatalog(catalog, printers.keySet(), bookings.resources.keySet(),
                    documentedBuildings, documentedClassrooms.keySet(), tableSeating, bookings.minimumOccupancy);
        } catch (Exception e) { throw new IllegalStateException("读取本地演示数据失败", e); }
    }

    private static void supplementTableAreas(AppDao dao, List<JSONObject> areas,
                                             Map<String, Space.TableSeating> seating) throws Exception {
        Map<String, Rows.Floor> floors = new LinkedHashMap<>();
        List<Rows.Space> additions = new ArrayList<>();
        List<Rows.Space> moved = new ArrayList<>();
        Map<String, Rows.Space> existing = new HashMap<>();
        for (Rows.Space row : dao.spaces()) existing.put(row.id, row);
        for (JSONObject item : areas) {
            String id = item.getString("id");
            Rows.Space row = space(id, item.getString("building"), item.getInt("floor"),
                    item.getString("name"), Space.TYPE_OPEN_SEATING, floors);
            row.showInPublicList = true;
            Space.TableSeating tables = seating.get(id);
            row.capacity = tables.tableCount * tables.seatsPerTable;
            Rows.Space previous = existing.get(id);
            if (previous == null) additions.add(row);
            else if (!previous.floorId.equals(row.floorId)) moved.add(row);
        }
        for (Rows.Floor floor : dao.floors()) floors.remove(floor.id);
        dao.insertFloors(new ArrayList<>(floors.values()));
        dao.insertSpaces(additions);
        for (Rows.Space row : moved) dao.updateOpenSeatingFloor(row.id, row.floorId);
    }

    private static void updateDocumentedClassrooms(AppDao dao, Set<String> buildings,
                                                   Map<String, JSONObject> rooms) throws Exception {
        Map<String, Rows.Floor> floors = new LinkedHashMap<>();
        Map<String, Rows.Floor> existingFloors = new HashMap<>();
        for (Rows.Floor floor : dao.floors()) existingFloors.put(floor.id, floor);
        Map<String, Rows.Space> existingRooms = new HashMap<>();
        List<String> retiredRoomIds = new ArrayList<>();
        for (Rows.Space row : dao.spaces()) {
            existingRooms.put(row.id, row);
            Rows.Floor floor = existingFloors.get(row.floorId);
            if (floor != null && buildings.contains(floor.buildingId) && "CLASSROOM".equals(row.type)
                    && !rooms.containsKey(row.id)) retiredRoomIds.add(row.id);
        }
        List<Rows.Space> additions = new ArrayList<>();
        List<Rows.SpaceFacility> facilities = new ArrayList<>();
        for (JSONObject item : rooms.values()) {
            Rows.Space expected = classroom(item, floors);
            Rows.Space existing = existingRooms.get(expected.id);
            if (existing == null) additions.add(expected);
            else if (existing.capacity != expected.capacity || !existing.size.equals(expected.size)
                    || !existing.name.equals(expected.name)) {
                dao.updateClassroomDetails(expected.id, expected.name, expected.size, expected.capacity);
            }
            tags(facilities, expected.id, item.optJSONArray("facilities"));
        }
        floors.keySet().removeAll(existingFloors.keySet());
        dao.insertFloors(new ArrayList<>(floors.values()));
        dao.insertSpaces(additions);

        Set<List<String>> savedFacilities = new HashSet<>(), desiredFacilities = new HashSet<>();
        for (Rows.SpaceFacility tag : dao.spaceFacilities()) {
            if (rooms.containsKey(tag.spaceId)) savedFacilities.add(Arrays.asList(tag.spaceId, tag.facilityCode));
        }
        for (Rows.SpaceFacility tag : facilities) desiredFacilities.add(Arrays.asList(tag.spaceId, tag.facilityCode));
        if (!savedFacilities.equals(desiredFacilities)) {
            dao.deleteSpaceFacilitiesForRooms(new ArrayList<>(rooms.keySet()));
            dao.insertSpaceFacilities(facilities);
        }
        if (!retiredRoomIds.isEmpty()) dao.deleteSeedNotesForSpaces(retiredRoomIds);
    }

    private static final class BookingSeed {
        final Map<String, Rows.Floor> floors = new LinkedHashMap<>();
        final Map<String, Rows.Space> spaces = new LinkedHashMap<>();
        final Map<String, Rows.BookingGroup> groups = new LinkedHashMap<>();
        final Map<String, Rows.BookingResource> resources = new LinkedHashMap<>();
        final Map<String, Integer> minimumOccupancy = new LinkedHashMap<>();

        void add(List<JSONObject> items, String category, String spaceType) throws Exception {
            for (JSONObject item : items) {
                String id = item.getString("id");
                Rows.Space row = space(id, item.getString("building"), item.getInt("floor"),
                        item.getString("name"), spaceType, floors);
                row.capacity = item.getInt("capacity");
                int minimum = item.optInt("minimumOccupancy");
                if (minimum > 0 && minimum < row.capacity) minimumOccupancy.put(id, minimum);
                row.showInPublicList = true;
                spaces.put(id, row);
                Rows.BookingGroup zone = group(groups, category, item.getString("zone"), "SLOTS");
                Rows.BookingResource booking = resource(id, zone.id, id, row.name, configuredUrl(item.optString("bookingUrl")));
                booking.externalId = item.getString("externalId");
                resources.put(id, booking);
            }
        }
    }

    private static void supplementBookings(AppDao dao, BookingSeed bookings) {
        Map<String, Rows.BookingResource> resources = new LinkedHashMap<>(bookings.resources);
        for (Rows.BookingResource row : dao.bookingResources()) resources.remove(row.id);
        if (resources.isEmpty()) return;

        Map<String, Rows.Floor> floors = new LinkedHashMap<>(bookings.floors);
        Map<String, Rows.Space> spaces = new LinkedHashMap<>(bookings.spaces);
        Map<String, Rows.BookingGroup> groups = new LinkedHashMap<>(bookings.groups);
        for (Rows.Floor floor : dao.floors()) floors.remove(floor.id);
        for (Rows.Space space : dao.spaces()) spaces.remove(space.id);
        for (Rows.BookingGroup group : dao.bookingGroups()) groups.remove(group.id);
        dao.insertFloors(new ArrayList<>(floors.values()));
        dao.insertSpaces(new ArrayList<>(spaces.values()));
        dao.insertBookingGroups(new ArrayList<>(groups.values()));
        dao.insertBookingResources(new ArrayList<>(resources.values()));

        // A previously published demo snapshot for the same zone covers the old set of rooms.
        Set<String> changedGroups = new LinkedHashSet<>();
        for (Rows.BookingResource resource : resources.values()) changedGroups.add(resource.groupId);
        List<String> groupIds = new ArrayList<>(changedGroups);
        dao.deleteDemoSlotsForGroups(groupIds);
        dao.deleteDemoSlotRunsForGroups(groupIds);
    }

    private static void supplementPrinters(AppDatabase db, Map<String, JSONObject> printers) throws Exception {
        AppDao dao = db.dao();
        // Keep old equipment rows for any user notes that still reference them.
        dao.deleteRetiredSeedEquipmentNotes(Facility.TYPE_PRINTER, new ArrayList<>(printers.keySet()));
        Map<String, JSONObject> missing = new LinkedHashMap<>(printers);
        for (Rows.Equipment device : dao.equipment()) missing.remove(device.id);
        if (missing.isEmpty()) return;

        Map<String, Rows.Floor> floors = new LinkedHashMap<>();
        Map<String, Rows.Space> spaces = new LinkedHashMap<>();
        List<Rows.Equipment> devices = new ArrayList<>();
        for (JSONObject item : missing.values()) devices.add(floorEquipment(item, floors, spaces));
        for (Rows.Floor floor : dao.floors()) floors.remove(floor.id);
        for (Rows.Space space : dao.spaces()) spaces.remove(space.id);
        dao.insertFloors(new ArrayList<>(floors.values()));
        dao.insertSpaces(new ArrayList<>(spaces.values()));
        dao.insertEquipment(devices);
    }

    private static void supplementCatalog(AppDatabase db, JSONArray catalog) throws Exception {
        Set<String> codes = new HashSet<>();
        for (Rows.Building b : db.dao().buildings()) codes.add(b.code);
        List<Rows.Building> rows = new ArrayList<>();
        for (int i = 0; i < catalog.length(); i++) {
            JSONObject item = catalog.getJSONObject(i); if (!codes.add(item.getString("code"))) continue;
            Rows.Building b = new Rows.Building(); b.id = item.getString("code"); b.code = b.id;
            b.name = item.getString("name"); b.campusZone = item.getString("campusZone"); b.sortOrder = i; rows.add(b);
        }
        db.dao().insertBuildings(rows);
    }

    private static void ensureSources(AppDatabase db) {
        Set<String> ids = new HashSet<>(); for (Rows.DataSource s : db.dao().dataSources()) ids.add(s.id);
        List<Rows.DataSource> missing = new ArrayList<>();
        for (String id : new String[]{TIMETABLE, BOOKING}) {
            if (ids.contains(id)) continue;
            Rows.DataSource s = new Rows.DataSource(); s.id = id; s.code = id; s.isDemo = true;
            s.name = TIMETABLE.equals(id) ? "演示课表" : "演示预约状态";
            s.defaultBookingUrl = ""; missing.add(s);
        }
        db.dao().insertDataSources(missing);
    }

    private static void insertMasterData(AppDatabase db, JSONObject seed) throws Exception {
        Map<String, Rows.Floor> floors = new LinkedHashMap<>();
        Map<String, Rows.Space> spaces = new LinkedHashMap<>();
        List<Rows.SpaceFacility> tags = new ArrayList<>();
        List<Rows.Equipment> devices = new ArrayList<>();
        for (JSONObject item : items(seed, "rooms")) {
            Rows.Space room = classroom(item, floors);
            spaces.put(room.id, room);
            tags(tags, room.id, item.optJSONArray("facilities"));
        }
        for (JSONObject item : items(seed, "facilities")) {
            String type = item.getString("type"), building = item.getString("building"); int floor = item.getInt("floor");
            if ("休息处".equals(type) || "开放座位区".equals(type)) {
                Rows.Space s = space(item.getString("id"), building, floor, building + " " + floor + "F " + type,
                        "休息处".equals(type) ? "PUBLIC_REST" : "OPEN_SEATING", floors);
                s.locationHint = item.getString("locationText"); s.showInPublicList = true; spaces.put(s.id, s);
            } else {
                devices.add(floorEquipment(item, floors, spaces));
            }
        }
        db.dao().insertFloors(new ArrayList<>(floors.values())); db.dao().insertSpaces(new ArrayList<>(spaces.values()));
        db.dao().insertSpaceFacilities(tags); db.dao().insertEquipment(devices);
    }

    private static Rows.Space classroom(JSONObject item, Map<String, Rows.Floor> floors) throws Exception {
        Rows.Space room = space(item.getString("id"), item.getString("building"), item.getInt("floor"),
                item.getString("name"), "CLASSROOM", floors);
        room.capacity = item.optInt("capacity");
        room.size = item.optString("size");
        room.subType = item.optString("subType", "CLASSROOM");
        room.showInPublicList = Space.SUB_DISCUSSION_AREA.equals(room.subType);
        return room;
    }

    private static void insertSeedNotes(AppDatabase db, JSONObject seed) throws Exception {
        Map<String, Rows.Equipment> byId = new HashMap<>();
        for (Rows.Equipment equipment : db.dao().equipment()) byId.put(equipment.id, equipment);
        List<Rows.User> users = new ArrayList<>(); List<Rows.Note> notes = new ArrayList<>();
        for (JSONObject item : items(seed, "notes")) {
            Rows.User u = new Rows.User(); u.id = "SEED-AUTHOR-" + item.getString("id"); u.displayName = item.optString("nickname", "匿名同学"); users.add(u);
            String target = item.getString("targetId"); Rows.Equipment e = byId.get(target);
            Rows.Note n = new Rows.Note(); n.id = item.getString("id"); n.authorId = u.id; n.spaceId = e == null ? target : e.spaceId;
            n.equipmentId = e == null ? null : target; n.type = item.getString("category"); n.body = item.getString("content"); n.status = "VISIBLE";
            n.createdAt = TimeProvider.now() - item.optLong("createdAtMinutesAgo", 60) * 60_000L; notes.add(n);
        }
        db.dao().insertUsers(users); db.dao().insertNotes(notes);
    }

    private static Rows.Equipment floorEquipment(JSONObject item, Map<String, Rows.Floor> floors,
                                                 Map<String, Rows.Space> spaces) throws Exception {
        String building = item.getString("building");
        int floor = item.getInt("floor");
        String parent = "FLOOR-AREA-" + building + "-" + floor;
        if (!spaces.containsKey(parent)) {
            spaces.put(parent, space(parent, building, floor, building + " " + floor + "F 公共区域", "PUBLIC_AREA", floors));
        }
        Rows.Equipment equipment = new Rows.Equipment();
        equipment.id = item.getString("id");
        equipment.spaceId = parent;
        equipment.type = item.getString("type");
        equipment.name = item.optString("name", equipment.type);
        equipment.locationHint = item.getString("locationText");
        return equipment;
    }

    private static Rows.Space space(String id, String building, int floor, String name, String type, Map<String, Rows.Floor> floors) {
        String floorId = building + ":F:" + floor;
        if (!floors.containsKey(floorId)) {
            Rows.Floor f = new Rows.Floor(); f.id = floorId; f.buildingId = building;
            f.code = floor == 0 ? "G" : floor < 0 ? "B" + (-floor) : floor + "F";
            f.sortOrder = floor; floors.put(floorId, f);
        }
        Rows.Space s = new Rows.Space(); s.id = id; s.floorId = floorId; s.code = id; s.name = name; s.type = type; return s;
    }
    private static void tags(List<Rows.SpaceFacility> rows, String spaceId, JSONArray values) throws Exception {
        if (values == null) return; Set<String> seen = new HashSet<>();
        for (int i = 0; i < values.length(); i++) {
            String value = values.getString(i); if (!seen.add(value)) continue;
            Rows.SpaceFacility tag = new Rows.SpaceFacility(); tag.spaceId = spaceId; tag.facilityCode = value; rows.add(tag);
        }
    }
    private static Rows.BookingGroup group(Map<String, Rows.BookingGroup> groups, String category, String label, String mode) {
        String id = category + ":" + label;
        if (!groups.containsKey(id)) {
            Rows.BookingGroup g = new Rows.BookingGroup(); g.id = id; g.category = category; g.label = label; g.displayMode = mode; g.sortOrder = groups.size(); groups.put(id, g);
        }
        return groups.get(id);
    }
    private static Rows.BookingResource resource(String id, String group, String space, String label, String url) {
        Rows.BookingResource r = new Rows.BookingResource(); r.id = id; r.externalId = id; r.groupId = group; r.spaceId = space;
        r.sourceId = BOOKING; r.label = label; r.officialUrl = url; return r;
    }
    private static String configuredUrl(String value) { return value.matches("https?://(www\\.)?xjtlu\\.edu\\.cn/?") ? "" : value; }

    private static void refreshDemoIfNeeded(AppDatabase db, JSONObject seed) throws Exception {
        long now = TimeProvider.now();
        String bookingPrefix = "DEMO-BOOKING-V" + seed.getJSONObject("meta").getInt("bookingScheduleVersion") + "-";
        List<Rows.SyncRun> existingRuns = db.dao().syncRuns();
        Set<String> outdatedBookingGroups = new LinkedHashSet<>();
        for (Rows.SyncRun run : existingRuns) {
            if (BOOKING.equals(run.sourceId) && "SLOTS".equals(run.dataKind) && !run.id.startsWith(bookingPrefix)) {
                outdatedBookingGroups.add(run.scopeKey);
            }
        }
        if (!outdatedBookingGroups.isEmpty()) {
            List<String> groupIds = new ArrayList<>(outdatedBookingGroups);
            db.dao().deleteDemoSlotsForGroups(groupIds);
            db.dao().deleteDemoSlotRunsForGroups(groupIds);
            existingRuns.removeIf(run -> BOOKING.equals(run.sourceId) && "SLOTS".equals(run.dataKind)
                    && outdatedBookingGroups.contains(run.scopeKey));
        }
        Map<String, List<JSONObject>> lectures = new HashMap<>(), slots = new HashMap<>();
        Set<String> seedRooms = new HashSet<>(); for (JSONObject r : items(seed, "rooms")) seedRooms.add(r.getString("id"));
        for (JSONObject t : items(seed, "lectures")) lectures.computeIfAbsent(t.getString("roomId"), x -> new ArrayList<>()).add(t);
        for (JSONObject t : items(seed, "bookableSlots")) slots.computeIfAbsent(t.getString("targetId"), x -> new ArrayList<>()).add(t);
        List<SnapshotImporter.Snapshot> snapshots = new ArrayList<>();
        for (Rows.Space space : db.dao().spaces()) {
            if (!"CLASSROOM".equals(space.type) || !seedRooms.contains(space.id)) continue;
            if (fresh(existingRuns, TIMETABLE, "EVENTS", space.id, now, -1, 8)) continue;
            SnapshotImporter.Snapshot s = new SnapshotImporter.Snapshot(run(TIMETABLE, "EVENTS", space.id, now));
            for (int offset = -1; offset <= 7; offset++) {
                Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai")); c.setTimeInMillis(dayStart(now, offset)); int day = c.get(Calendar.DAY_OF_WEEK); day = day == Calendar.SUNDAY ? 7 : day - 1;
                for (JSONObject t : lectures.getOrDefault(space.id, Collections.emptyList())) {
                    if (t.getInt("day") != day) continue;
                    Rows.ClassroomEvent e = new Rows.ClassroomEvent(); e.syncRunId = s.run.id; e.spaceId = space.id;
                    e.externalOccurrenceId = space.id + ":" + dayStart(now, offset) + ":" + t.getInt("period"); e.id = s.run.id + ":" + e.externalOccurrenceId;
                    e.startsAt = minuteAt(now, offset, t.getInt("startMin")); e.endsAt = minuteAt(now, offset, t.getInt("endMin"));
                    e.course = t.optString("course"); e.teacher = t.optString("teacher"); s.events.add(e);
                }
            }
            snapshots.add(s);
        }
        List<Rows.BookingResource> resources = db.dao().bookingResources();
        for (Rows.BookingGroup group : db.dao().bookingGroups()) {
            if (!"SLOTS".equals(group.displayMode) || fresh(existingRuns, BOOKING, "SLOTS", group.id, now, -1, 3)) continue;
            Rows.SyncRun bookingRun = run(BOOKING, "SLOTS", group.id, now);
            bookingRun.id = bookingPrefix + UUID.randomUUID();
            SnapshotImporter.Snapshot s = new SnapshotImporter.Snapshot(bookingRun);
            for (Rows.BookingResource r : resources) {
                if (!group.id.equals(r.groupId) || !BOOKING.equals(r.sourceId)) continue;
                for (JSONObject t : slots.getOrDefault(r.id, Collections.emptyList())) {
                    int off = t.getInt("dayOffset"); Rows.BookingSlot slot = new Rows.BookingSlot();
                    slot.id = s.run.id + ":" + r.id + ":" + off + ":" + t.getInt("period"); slot.resourceId = r.id; slot.syncRunId = s.run.id;
                    slot.startsAt = minuteAt(now, off, t.getInt("startMin")); slot.endsAt = minuteAt(now, off, t.getInt("endMin"));
                    slot.rawStatus = t.optString("status"); slot.status = SnapshotImporter.normalizeSlotStatus(slot.rawStatus); s.slots.add(slot);
                }
            }
            if (!s.slots.isEmpty()) snapshots.add(s);
        }
        SnapshotImporter.publish(db, snapshots);
    }
    private static boolean fresh(List<Rows.SyncRun> runs, String source, String kind, String scope, long now, int from, int until) {
        for (Rows.SyncRun r : runs) {
            if (source.equals(r.sourceId) && kind.equals(r.dataKind) && scope.equals(r.scopeKey)
                    && "SUCCESS".equals(r.status) && r.fetchedAt >= dayStart(now, 0) && r.fetchedAt <= now
                    && r.windowStart <= dayStart(now, from) && r.windowEnd >= dayStart(now, until)) return true;
        }
        return false;
    }
    private static Rows.SyncRun run(String source, String kind, String scope, long now) {
        Rows.SyncRun r = new Rows.SyncRun(); r.id = "DEMO-" + UUID.randomUUID(); r.sourceId = source; r.dataKind = kind; r.scopeKey = scope;
        r.windowStart = dayStart(now, -1); r.windowEnd = dayStart(now, "EVENTS".equals(kind) ? 8 : 3); r.fetchedAt = now; return r;
    }
    public static long dayStart(long now, int offset) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai")); c.setTimeInMillis(now); c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.DAY_OF_MONTH, offset); return c.getTimeInMillis();
    }
    private static long minuteAt(long now, int offset, int minute) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai")); c.setTimeInMillis(dayStart(now, offset)); c.add(Calendar.MINUTE, minute); return c.getTimeInMillis();
    }
    private static List<JSONObject> items(JSONObject root, String key) throws Exception {
        JSONArray array = root.getJSONArray(key); List<JSONObject> list = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) list.add(array.getJSONObject(i)); return list;
    }
    private static String read(Context context, String name) throws Exception {
        try (InputStream in = context.getAssets().open(name); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int n; while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n); return out.toString("UTF-8");
        }
    }
}
