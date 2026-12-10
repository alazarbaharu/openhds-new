package org.openhds.mobile.database.queries;

import java.util.ArrayList;
import java.util.List;

import org.openhds.mobile.OpenHDS;

import android.content.ContentResolver;
import android.database.Cursor;

/**
 * Read access to the events downloaded from the server at sync (in/out
 * migrations, deaths, pregnancy observations and outcomes), for checks during
 * data collection.
 */
public final class SyncedEvents {

    /** One downloaded event. Field meaning per type is described in {@link OpenHDS.Events}. */
    public static final class Event {
        public final String type;
        public final String uuid;
        public final String individual;
        public final String otherIndividual;
        public final String location;
        public final String visit;
        public final String date;
        public final String date2;
        public final String detail;
        public final String detail2;
        public final String parent;

        Event(Cursor c) {
            type = c.getString(0);
            uuid = c.getString(1);
            individual = c.getString(2);
            otherIndividual = c.getString(3);
            location = c.getString(4);
            visit = c.getString(5);
            date = c.getString(6);
            date2 = c.getString(7);
            detail = c.getString(8);
            detail2 = c.getString(9);
            parent = c.getString(10);
        }
    }

    private static final String[] COLUMNS = { OpenHDS.Events.COLUMN_TYPE, OpenHDS.Events.COLUMN_UUID,
            OpenHDS.Events.COLUMN_INDIVIDUAL, OpenHDS.Events.COLUMN_OTHER_INDIVIDUAL, OpenHDS.Events.COLUMN_LOCATION,
            OpenHDS.Events.COLUMN_VISIT, OpenHDS.Events.COLUMN_DATE, OpenHDS.Events.COLUMN_DATE2,
            OpenHDS.Events.COLUMN_DETAIL, OpenHDS.Events.COLUMN_DETAIL2, OpenHDS.Events.COLUMN_PARENT };

    private SyncedEvents() {
    }

    /** All events of an individual (as the person, mother or child), oldest first. */
    public static List<Event> forIndividual(ContentResolver resolver, String extId) {
        return query(resolver, OpenHDS.Events.COLUMN_INDIVIDUAL + "=? AND " + OpenHDS.Events.COLUMN_TYPE + "!=?",
                new String[] { extId, OpenHDS.Events.TYPE_CUSTOM_VALUE });
    }

    /** Events of one type for an individual, oldest first. */
    public static List<Event> forIndividual(ContentResolver resolver, String extId, String type) {
        return query(resolver, OpenHDS.Events.COLUMN_INDIVIDUAL + "=? AND " + OpenHDS.Events.COLUMN_TYPE + "=?",
                new String[] { extId, type });
    }

    /** The most recent event of an individual, or null. */
    public static Event latest(ContentResolver resolver, String extId) {
        List<Event> events = forIndividual(resolver, extId);
        return events.isEmpty() ? null : events.get(events.size() - 1);
    }

    /** True when the server has a death for this individual. */
    public static boolean isDead(ContentResolver resolver, String extId) {
        return !forIndividual(resolver, extId, OpenHDS.Events.TYPE_DEATH).isEmpty();
    }

    /** The children (outcome rows) of a pregnancy outcome. */
    public static List<Event> outcomeChildren(ContentResolver resolver, String pregnancyOutcomeUuid) {
        return query(resolver, OpenHDS.Events.COLUMN_PARENT + "=?", new String[] { pregnancyOutcomeUuid });
    }

    /**
     * A custom field value downloaded from the server, or null.
     * @param entity record type as on the server (Location, Individual...)
     * @param key the record's extId (uuid for events)
     */
    public static String customValue(ContentResolver resolver, String entity, String key, String field) {
        List<Event> rows = query(resolver, OpenHDS.Events.COLUMN_TYPE + "=? AND " + OpenHDS.Events.COLUMN_OTHER_INDIVIDUAL
                + "=? AND " + OpenHDS.Events.COLUMN_INDIVIDUAL + "=? AND " + OpenHDS.Events.COLUMN_DETAIL + "=?",
                new String[] { OpenHDS.Events.TYPE_CUSTOM_VALUE, entity, key, field });
        return rows.isEmpty() ? null : rows.get(0).detail2;
    }

    private static List<Event> query(ContentResolver resolver, String where, String[] args) {
        List<Event> result = new ArrayList<Event>();
        Cursor c;
        try {
            c = resolver.query(OpenHDS.Events.CONTENT_ID_URI_BASE, COLUMNS, where, args,
                    OpenHDS.Events.COLUMN_DATE + ", " + OpenHDS.Events._ID);
        } catch (RuntimeException e) {
            return result;
        }
        if (c == null) {
            return result;
        }
        try {
            while (c.moveToNext()) {
                result.add(new Event(c));
            }
        } finally {
            c.close();
        }
        return result;
    }
}
