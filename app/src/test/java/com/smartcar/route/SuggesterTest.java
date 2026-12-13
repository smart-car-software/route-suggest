/*
 * Copyright © 2026 smart-car-software contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.smartcar.route;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SuggesterTest {
    static final ZoneId MSK = ZoneId.of("Europe/Moscow");
    static final double[] HOME = {55.800, 49.100};
    static final double[] WORK = {55.750, 49.200};
    static final double[] GYM = {55.780, 49.150};
    static final double[] SHOP = {55.820, 49.050};
    static final List<Place> YANDEX = Arrays.asList(
            new Place(Place.Kind.HOME, "Дом", "", HOME[0], HOME[1]),
            new Place(Place.Kind.WORK, "Работа", "", WORK[0], WORK[1]),
            new Place(Place.Kind.BOOKMARK, "Ice Power", "", GYM[0], GYM[1] + 0.001));

    static long at(int month, int day, int hour, int minute) {
        return LocalDateTime.of(2026, month, day, hour, minute).atZone(MSK).toInstant().toEpochMilli();
    }

    static Trip trip(long startMs, double[] from, double[] to) {
        return new Trip(startMs, from[0], from[1], startMs + 20 * 60_000L, to[0], to[1]);
    }

    static Suggester.Input input(long now, double[] here, List<Trip> trips, List<Place> places) {
        Suggester.Input in = new Suggester.Input();
        in.nowMs = now;
        in.zone = MSK;
        if (here != null) {
            in.hereLat = here[0];
            in.hereLon = here[1];
        }
        in.trips = trips;
        in.places = places;
        return in;
    }

    static List<String> rows(List<Suggestion> s) {
        List<String> out = new ArrayList<>();
        for (Suggestion x : s) out.add(x.row);
        return out;
    }

    private static Suggester.Input gymStops(String secondAddress) {
        return gymStops(secondAddress, new double[]{GYM[0] + 0.003, GYM[1]});
    }

    private static Suggester.Input gymStops(String secondAddress, double[] parking) {
        List<Trip> trips = new ArrayList<>();
        for (int d = 1; d <= 3; d++) {
            trips.add(trip(at(11, d, 10, 0), HOME, GYM)
                    .withLabel("Ice Power fitness", "ул. Зорге, 66", false));
            trips.add(trip(at(11, d, 12, 0), HOME, parking)
                    .withLabel("Ice Power fitness", secondAddress, false));
        }
        return input(at(11, 10, 18, 0), HOME, trips, Collections.emptyList());
    }

    @Test
    public void twoParkingAreasAtOneGymGiveOneDestination() {
        Suggester.Input in = gymStops("Казань, улица Зорге 66");
        assertEquals(Collections.singletonList("Ice Power fitness"), rows(Suggester.suggest(in)));
        assertEquals(rows(Suggester.suggest(in)), rows(Suggester.menu(in)));
    }

    @Test
    public void sameNameAtDifferentAddressesKeepsBothDestinations() {
        Suggester.Input in = gymStops("ул. Зорге, 68");
        assertEquals(2, Suggester.suggest(in).size());
        assertEquals(2, Suggester.menu(in).size());
    }

    @Test
    public void parkingAreasWithoutAddressesStillGiveOneGym() {
        assertEquals(1, Suggester.suggest(gymStops(null)).size());
    }

    @Test
    public void distantBranchesWithoutAddressesStaySeparate() {
        assertEquals(2, Suggester.suggest(gymStops(null, SHOP)).size());
    }

    // 2026-11-10 is a Tuesday.
    @Test
    public void everyTuesdayToTheGym() {
        List<Trip> trips = Arrays.asList(trip(at(10, 20, 18, 5), HOME, GYM),
                trip(at(10, 27, 17, 50), HOME, GYM), trip(at(11, 3, 18, 20), HOME, GYM));
        List<Suggestion> s = Suggester.suggest(input(at(11, 10, 17, 45), HOME, trips, YANDEX));
        assertEquals(Arrays.asList("Ice Power · по вторникам", "На работу"), rows(s));
        assertEquals(Suggestion.Kind.ROUTINE, s.get(0).kind);
        assertEquals("Ice Power", s.get(0).name);
        // Wednesday: not a routine (and three drives are «frequent»).
        List<Suggestion> wed = Suggester.suggest(input(at(11, 11, 17, 45), HOME, trips, YANDEX));
        assertEquals(Arrays.asList("На работу", "Ice Power"), rows(wed));
        // Tuesday morning: out of the window.
        List<Suggestion> morning = Suggester.suggest(input(at(11, 10, 9, 0), HOME, trips, YANDEX));
        assertEquals("На работу", morning.get(0).row);
    }

    static final double[] CAFE = {55.700, 49.300};
    static final double[] POOL = {55.710, 49.310};
    static final double[] AUNT = {55.720, 49.320};

    @Test
    public void menuHasEveryPlaceByHowOftenDriven() {
        List<Place> places = new ArrayList<>(YANDEX);
        places.add(new Place(Place.Kind.BOOKMARK, "Кафе", "", CAFE[0], CAFE[1]));
        places.add(new Place(Place.Kind.BOOKMARK, "Бассейн", "", POOL[0], POOL[1]));
        places.add(new Place(Place.Kind.BOOKMARK, "Аптека", "Ленина 1", Double.NaN, Double.NaN));
        List<Trip> trips = new ArrayList<>(Arrays.asList(trip(at(10, 20, 18, 5), HOME, GYM),
                trip(at(10, 27, 17, 50), HOME, GYM), trip(at(11, 3, 18, 20), HOME, GYM)));
        // Cafe once, the pool twice, work four times (mornings), the aunt (no bookmark) 3 times.
        trips.add(trip(at(11, 1, 12, 0), HOME, CAFE));
        trips.add(trip(at(11, 2, 12, 0), HOME, POOL));
        trips.add(trip(at(11, 4, 12, 0), HOME, POOL));
        for (int d = 2; d <= 5; d++) trips.add(trip(at(10, d, 8, 0), HOME, WORK));
        for (int d = 6; d <= 8; d++) trips.add(trip(at(10, d, 13, 0), HOME, AUNT));

        // Tuesday 17:45 at work: the gym is the routine, then home, then all the rest.
        List<Suggestion> s = Suggester.menu(input(at(11, 10, 17, 45), WORK, trips, places));
        assertEquals(Arrays.asList("Ice Power · по вторникам", "Домой", "Место в 8,2 км",
                "Бассейн", "Кафе", "Аптека"), rows(s));
        assertEquals("Аптека, Ленина 1", s.get(5).query);
        // At home: work comes in its place among the rest, by its four drives.
        List<Suggestion> h = Suggester.menu(input(at(11, 10, 17, 45), HOME, trips, places));
        assertEquals(Arrays.asList("Ice Power · по вторникам", "На работу", "Место в 16 км",
                "Бассейн", "Кафе", "Аптека"), rows(h));
        // The card at start keeps its own short list.
        assertTrue(Suggester.suggest(input(at(11, 10, 17, 45), HOME, trips, places)).size()
                <= Suggester.MAX_ROWS);
    }

    @Test
    public void routeToTheNavigatorsPointNotWhereTheCarStopped() {
        // Parked on the far side of the building, ~120 m from the entrance the Navigator had.
        double[] parked = {CAFE[0] + 0.0011, CAFE[1]};
        List<Trip> trips = new ArrayList<>();
        for (int d = 1; d <= 3; d++) trips.add(trip(at(11, d, 12, 0), HOME, parked));
        trips.set(2, trips.get(2).withNaviName("Кафе Ромашка").withDest(CAFE[0], CAFE[1]));
        List<Suggestion> s = Suggester.menu(input(at(11, 10, 17, 45), HOME, trips, YANDEX));
        Suggestion cafe = null;
        for (Suggestion x : s) if (x.row.equals("Кафе Ромашка")) cafe = x;
        assertEquals(CAFE[0], cafe.lat, 1e-9);
        assertEquals(CAFE[1], cafe.lon, 1e-9);
        // A bookmark there wins: Yandex's own point.
        List<Place> places = new ArrayList<>(YANDEX);
        places.add(new Place(Place.Kind.BOOKMARK, "Ромашка", "", CAFE[0] + 0.0005, CAFE[1]));
        Suggestion b = Suggester.menu(input(at(11, 10, 17, 45), HOME, trips, places)).get(1);
        assertEquals("Ромашка", b.row);
        assertEquals(CAFE[0] + 0.0005, b.lat, 1e-9);
    }

    @Test
    public void organisationBookmarkCountsTheDrivesUnderItsName() {
        List<Place> places = new ArrayList<>(YANDEX);
        places.add(new Place(Place.Kind.BOOKMARK, "Ромашка", "Баумана 5", Double.NaN, Double.NaN));
        places.add(new Place(Place.Kind.BOOKMARK, "Аптека", "", CAFE[0] + 0.05, CAFE[1]));
        List<Trip> trips = new ArrayList<>();
        for (int d = 1; d <= 2; d++) {
            trips.add(trip(at(11, d, 12, 0), HOME, POOL).withNaviName("Ромашка")
                    .withDest(POOL[0] + 0.0005, POOL[1]));
        }
        List<Suggestion> s = Suggester.menu(input(at(11, 10, 17, 45), HOME, trips, places));
        // Two drives: above the bookmarks never driven to, with the Navigator's point.
        assertEquals(Arrays.asList("На работу", "Ромашка", "Ice Power", "Аптека"), rows(s));
        assertEquals(POOL[0] + 0.0005, s.get(1).lat, 1e-9);
        assertEquals("", s.get(1).query);
    }

    @Test
    public void aDriveAfterAnAliceRowIsNamedAfterIt() {
        Suggestion alice = new Suggestion(Suggestion.Kind.FREQUENT, "Ice Power fitness",
                "Ice Power fitness", Double.NaN, Double.NaN, "Ice Power fitness, ул. Рихарда Зорге, 66");
        long chosen = at(11, 10, 18, 0);
        Trip soon = trip(chosen + 2 * 60_000L, HOME, GYM);
        assertEquals("Ice Power fitness", Suggester.chosenName(alice, chosen, soon));
        assertNull(Suggester.chosenName(alice, chosen, trip(chosen + 20 * 60_000L, HOME, GYM)));
        // A row with a point: by where the drive ended.
        Suggestion home = new Suggestion(Suggestion.Kind.HOME, "Домой", "Дом", HOME[0], HOME[1], "");
        assertEquals("Дом", Suggester.chosenName(home, chosen, trip(chosen + 60_000L, WORK, HOME)));
        assertNull(Suggester.chosenName(home, chosen, trip(chosen + 60_000L, WORK, SHOP)));
        // A label is no name.
        Suggestion unnamed = new Suggestion(Suggestion.Kind.FREQUENT, "Место в 2 км", "", GYM[0], GYM[1], "");
        assertNull(Suggester.chosenName(unnamed, chosen, trip(chosen + 60_000L, HOME, GYM)));
    }

    @Test
    public void bookmarkAddressMatchesTheNavigatorsTitle() {
        assertTrue(Suggester.sameAddress("ул. Рихарда Зорге, 66", "улица Рихарда Зорге, 66"));
        assertTrue(Suggester.sameAddress("ул. Рихарда Зорге, 66", "Казань, улица Рихарда Зорге 66"));
        assertFalse(Suggester.sameAddress("ул. Рихарда Зорге, 66", "улица Рихарда Зорге, 6"));
        assertFalse(Suggester.sameAddress("ул. Рихарда Зорге, 66", "улица Рихарда Зорге, 66А"));
        assertFalse(Suggester.sameAddress("Казань", "Казань"));
        assertFalse(Suggester.sameAddress("Казань, ул. Баумана, 15", "улица Баумана 1"));
        assertFalse(Suggester.sameAddress("Республика Татарстан, Казань, улица Рихарда Зорге, 66",
                "улица Рихарда Зорге 6"));
        assertTrue(Suggester.sameAddress("Республика Татарстан, Казань, улица Рихарда Зорге, 66",
                "улица Рихарда Зорге 66"));
        // A drive the Navigator kept as an address: the organisation bookmark gets it.
        List<Place> places = new ArrayList<>(YANDEX);
        places.add(new Place(Place.Kind.BOOKMARK, "Ice Power fitness", "ул. Рихарда Зорге, 66",
                Double.NaN, Double.NaN));
        List<Trip> trips = new ArrayList<>();
        for (int d = 1; d <= 3; d++) {
            trips.add(new Trip(0, at(11, d, 12, 0), HOME[0], HOME[1], at(11, d, 12, 20), POOL[0],
                    POOL[1], null, "улица Рихарда Зорге, 66", true).withDest(POOL[0], POOL[1]));
        }
        List<Suggestion> s = Suggester.menu(input(at(11, 10, 17, 45), HOME, trips, places));
        assertEquals("Ice Power fitness", s.get(1).row);
        assertTrue(s.get(1).hasGeo());
        assertEquals(s.size(), new java.util.HashSet<>(rows(s)).size()); // the address row is not there twice
    }

    @Test
    public void yandexPointFromAnEarlierAliceRouteForOffline() {
        List<Place> places = new ArrayList<>(YANDEX);
        places.add(new Place(Place.Kind.BOOKMARK, "Ромашка", "Баумана 5", Double.NaN, Double.NaN));
        Suggester.Input in = input(at(11, 10, 17, 45), HOME, Collections.emptyList(), places);
        in.events = Collections.singletonList(new CalEvent("Ужин", at(11, 10, 18, 0),
                at(11, 10, 20, 0), "Кафе, Ленина 5", "", Double.NaN, Double.NaN).geocodedAt(SHOP[0], SHOP[1]));
        java.util.Map<String, double[]> learned = new java.util.HashMap<>();
        learned.put(EventFilter.norm("Ромашка, Баумана 5"), new double[]{CAFE[0], CAFE[1]});
        learned.put(EventFilter.norm("Кафе, Ленина 5"), new double[]{POOL[0], POOL[1]});
        in.learned = learned;
        List<Suggestion> s = Suggester.menu(in);
        // The event: Yandex's point instead of ours, the text kept for Alice.
        assertEquals(POOL[0], s.get(0).lat, 1e-9);
        assertEquals("Кафе, Ленина 5", s.get(0).query);
        Suggestion romashka = null;
        for (Suggestion x : s) if (x.row.equals("Ромашка")) romashka = x;
        assertEquals(CAFE[0], romashka.lat, 1e-9);
        assertEquals("Ромашка, Баумана 5", romashka.query);
        // Online Alice, offline the point.
        assertTrue(Navigator.viaAlice(romashka, true));
        assertTrue(Navigator.candidates(romashka, false).get(0)[1].startsWith("yandexnavi://build_route_on_map"));
    }

    @Test
    public void geocodedEventGoesByItsText() {
        Suggester.Input in = input(at(11, 10, 17, 45), HOME, Collections.emptyList(), YANDEX);
        in.events = Arrays.asList(
                new CalEvent("Ужин", at(11, 10, 18, 0), at(11, 10, 20, 0), "Ромашка, Баумана 5", "",
                        Double.NaN, Double.NaN).geocodedAt(SHOP[0], SHOP[1]),
                new CalEvent("Врач", at(11, 10, 18, 30), at(11, 10, 19, 0), "Клиника", "",
                        CAFE[0], CAFE[1]));
        List<Suggestion> s = Suggester.suggest(in);
        assertEquals("Ромашка, Баумана 5", s.get(0).query);
        assertTrue(s.get(0).hasGeo());
        // The calendar's own coordinates: the route goes there.
        assertEquals("", s.get(1).query);
    }

    @Test
    public void aLaterCheckKnowsWhatWasOffered() {
        Suggester.Input in = input(at(11, 10, 17, 45), HOME, Collections.emptyList(), YANDEX);
        List<Suggestion> before = Suggester.suggest(in);
        java.time.LocalDate day = java.time.LocalDate.of(2026, 11, 10);
        assertTrue(Suggester.explicitKeys(before, day).isEmpty()); // «На работу» only
        in.events = Collections.singletonList(new CalEvent("Ужин", at(11, 10, 18, 0),
                at(11, 10, 20, 0), "", "", SHOP[0], SHOP[1]));
        List<String> keys = Suggester.explicitKeys(Suggester.suggest(in), day);
        assertEquals(Collections.singletonList("2026-11-10|EVENT|Ужин · 18:00"), keys);
        // The next day the same row is new again.
        assertFalse(keys.containsAll(Suggester.explicitKeys(Suggester.suggest(in),
                java.time.LocalDate.of(2026, 11, 11))));
    }

    @Test
    public void cardOnlyForAnEventOrARoutine() {
        List<Trip> trips = Arrays.asList(trip(at(10, 20, 18, 5), HOME, GYM),
                trip(at(10, 27, 17, 50), HOME, GYM), trip(at(11, 3, 18, 20), HOME, GYM));
        assertTrue(Suggester.worthAsking(Suggester.suggest(input(at(11, 10, 17, 45), HOME, trips, YANDEX))));
        // Wednesday: only «На работу» and the frequent gym — no card at start.
        assertFalse(Suggester.worthAsking(Suggester.suggest(input(at(11, 11, 17, 45), HOME, trips, YANDEX))));
        Suggester.Input in = input(at(11, 11, 17, 45), HOME, trips, YANDEX);
        in.events = Collections.singletonList(new CalEvent("Ужин", at(11, 11, 18, 0),
                at(11, 11, 20, 0), "", "", SHOP[0], SHOP[1]));
        assertTrue(Suggester.worthAsking(Suggester.suggest(in)));
    }

    @Test
    public void menuEventFirst() {
        Suggester.Input in = input(at(11, 10, 17, 45), HOME, Collections.emptyList(), YANDEX);
        in.events = Collections.singletonList(new CalEvent("Ужин", at(11, 10, 18, 0),
                at(11, 10, 20, 0), "", "", SHOP[0], SHOP[1]));
        assertEquals(Arrays.asList("Ужин · 18:00", "На работу", "Ice Power"),
                rows(Suggester.menu(in)));
    }

    @Test
    public void aPlaceInTheCalendarIsOnlyTheEvent() {
        // An organisation bookmark (no point) and an event at its address, geocoded by us.
        List<Place> places = new ArrayList<>(YANDEX);
        places.add(new Place(Place.Kind.BOOKMARK, "Ромашка", "улица Баумана, 5", Double.NaN,
                Double.NaN));
        Suggester.Input in = input(at(11, 10, 17, 45), HOME, Collections.emptyList(), places);
        in.events = Collections.singletonList(new CalEvent("Ужин", at(11, 10, 18, 0),
                at(11, 10, 20, 0), "ул. Баумана, 5", "", Double.NaN, Double.NaN)
                .geocodedAt(SHOP[0], SHOP[1]));
        assertEquals(Arrays.asList("Ужин · 18:00", "На работу", "Ice Power"),
                rows(Suggester.menu(in)));
        // The bookmark's name in the location.
        in.events = Collections.singletonList(new CalEvent("Ужин", at(11, 10, 18, 0),
                at(11, 10, 20, 0), "Ромашка, Казань", "", SHOP[0], SHOP[1]));
        assertEquals(Arrays.asList("Ужин · 18:00", "На работу", "Ice Power"),
                rows(Suggester.menu(in)));
        // Not in the calendar: the bookmark is there.
        in.events = Collections.emptyList();
        assertEquals(Arrays.asList("На работу", "Ice Power", "Ромашка"), rows(Suggester.menu(in)));
    }

    @Test
    public void aRoutineInTheCalendarIsOnlyTheEvent() {
        List<Trip> trips = Arrays.asList(trip(at(10, 20, 18, 5), HOME, GYM),
                trip(at(10, 27, 17, 50), HOME, GYM), trip(at(11, 3, 18, 20), HOME, GYM));
        Suggester.Input in = input(at(11, 10, 17, 45), HOME, trips, YANDEX);
        // An address Nominatim did not find: no point to tell the places apart, the name does.
        in.events = Collections.singletonList(new CalEvent("Тренировка", at(11, 10, 18, 30),
                at(11, 10, 20, 0), "Ice Power", "", Double.NaN, Double.NaN));
        assertEquals(Arrays.asList("Тренировка · 18:30", "На работу"), rows(Suggester.suggest(in)));
        assertEquals(Arrays.asList("Тренировка · 18:30", "На работу"), rows(Suggester.menu(in)));
    }

    @Test
    public void homeIsNotAWordOfTheLocation() {
        Suggester.Input in = input(at(11, 10, 17, 45), SHOP, Collections.emptyList(), YANDEX);
        in.events = Collections.singletonList(new CalEvent("Концерт", at(11, 10, 18, 0),
                at(11, 10, 20, 0), "Дом культуры, Ленина 5", "", CAFE[0], CAFE[1]));
        assertEquals(Arrays.asList("Концерт · 18:00", "Домой"), rows(Suggester.suggest(in)));
    }

    @Test
    public void nothingToOfferThenHomeOrWork() {
        List<Trip> none = Collections.emptyList();
        assertEquals(Collections.singletonList("На работу"),
                rows(Suggester.suggest(input(at(11, 8, 9, 0), HOME, none, YANDEX))));
        assertEquals(Collections.singletonList("Домой"),
                rows(Suggester.suggest(input(at(11, 8, 9, 0), SHOP, none, YANDEX))));
        // At work: home.
        assertEquals(Collections.singletonList("Домой"),
                rows(Suggester.suggest(input(at(11, 8, 19, 0), WORK, none, YANDEX))));
        // No fix: home, as «not known to be at home».
        assertEquals(Collections.singletonList("Домой"),
                rows(Suggester.suggest(input(at(11, 8, 9, 0), null, none, YANDEX))));
        // Nothing known at all.
        assertTrue(Suggester.suggest(input(at(11, 8, 9, 0), HOME, none,
                Collections.emptyList())).isEmpty());
    }

    @Test
    public void calendarFirst() {
        Suggester.Input in = input(at(11, 10, 17, 45), HOME, Collections.emptyList(), YANDEX);
        in.events = Arrays.asList(
                new CalEvent("Врач", at(11, 10, 18, 30), at(11, 10, 19, 0), "Чистопольская 20", "",
                        Double.NaN, Double.NaN),
                new CalEvent("Ужин", at(11, 10, 18, 0), at(11, 10, 20, 0), "Ленина 5", "Ильяс",
                        SHOP[0], SHOP[1]),
                new CalEvent("Совещание", at(11, 10, 17, 0), at(11, 10, 18, 0), "", "",
                        WORK[0], WORK[1]),
                new CalEvent("Было", at(11, 10, 16, 0), at(11, 10, 17, 0), "", "", GYM[0], GYM[1]));
        List<Suggestion> s = Suggester.suggest(in);
        assertEquals(Arrays.asList("Совещание · идёт", "Ужин · 18:00", "Врач · 18:30"), rows(s));
        assertEquals("Ильяс", s.get(1).name);
        assertFalse(s.get(2).hasGeo());
        assertEquals("Чистопольская 20", s.get(2).query);
        // «На работу» is the same place as the meeting: one row.
    }

    @Test
    public void notWhereTheCarIs() {
        Suggester.Input in = input(at(11, 10, 17, 45), GYM, Collections.emptyList(), YANDEX);
        in.events = Collections.singletonList(new CalEvent("Тренировка", at(11, 10, 18, 0),
                at(11, 10, 19, 0), "", "", GYM[0], GYM[1]));
        assertEquals(Collections.singletonList("Домой"), rows(Suggester.suggest(in)));
    }

    @Test
    public void frequentPlacesNamedByAddressOrChoice() {
        List<Trip> trips = new ArrayList<>();
        // Shop: four drives at scattered times, named by the address only.
        trips.add(trip(at(9, 1, 10, 0), HOME, SHOP).withLabel(null, "Баумана 1", false));
        trips.add(trip(at(9, 20, 15, 0), HOME, SHOP).withLabel(null, "Баумана 1", false));
        trips.add(trip(at(10, 9, 12, 0), HOME, SHOP).withLabel(null, "Баумана 3", false));
        trips.add(trip(at(10, 30, 20, 0), HOME, SHOP).withLabel("Ашан", "Баумана 1", true));
        List<Suggestion> s = Suggester.suggest(input(at(11, 8, 9, 0), HOME, trips, YANDEX));
        assertEquals(Arrays.asList("На работу", "Ашан"), rows(s));
        trips.set(3, trip(at(10, 30, 20, 0), HOME, SHOP));
        s = Suggester.suggest(input(at(11, 8, 9, 0), HOME, trips, YANDEX));
        assertEquals("Баумана 1", s.get(1).row);
    }

    @Test
    public void dailyRoutineAndLearnedHomeWork() {
        List<Trip> trips = new ArrayList<>();
        for (int d = 2; d <= 6; d++) { // Mon–Fri 2–6 Nov: to work at 8:30, back at 19:00
            trips.add(trip(at(11, d, 8, 30), HOME, WORK));
            trips.add(trip(at(11, d, 19, 0), WORK, HOME));
        }
        // No Yandex: home and work are learned from the drives.
        List<Suggestion> s = Suggester.suggest(input(at(11, 9, 8, 20), HOME, trips,
                Collections.emptyList()));
        assertEquals(Suggestion.Kind.ROUTINE, s.get(0).kind);
        assertTrue(s.get(0).row.endsWith("обычно в это время"));
        assertEquals(1, s.size()); // «На работу» and «work, frequent» are the same place
        List<Suggestion> evening = Suggester.suggest(input(at(11, 9, 18, 45), WORK, trips,
                Collections.emptyList()));
        assertEquals(Suggestion.Kind.ROUTINE, evening.get(0).kind);
        Suggester.Cluster home = null;
        for (Suggester.Cluster c : Suggester.clusters(trips)) if (c.trips.size() == 5 && Geo.meters(c.lat, c.lon, HOME[0], HOME[1]) < 10) home = c;
        assertTrue(home != null);
        Place learned = Suggester.homeOrLearned(Collections.emptyList(), Suggester.clusters(trips), MSK);
        assertEquals(HOME[0], learned.lat, 1e-6);
    }

    @Test
    public void atMostSixRows() {
        List<Trip> trips = new ArrayList<>();
        for (int p = 0; p < 10; p++) {
            double[] to = {55.70 + p * 0.01, 49.30};
            for (int k = 0; k < 4; k++) trips.add(trip(at(10, 1 + p + k * 5, 10, 0), HOME, to));
        }
        Suggester.Input in = input(at(11, 8, 9, 0), HOME, trips, YANDEX);
        List<Suggestion> s = Suggester.suggest(in);
        assertEquals(1 + Suggester.FREQUENT_ROWS, s.size());
        assertTrue(s.size() <= Suggester.MAX_ROWS);
    }
}
