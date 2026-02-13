# Test Cases - TaraRumPum

## Scope
- Authentication
- Itinerary generation
- Route overlays and POI categories
- Free vs monthly Pro gating
- Feedback and token rewards
- Reviewer profiles/contact visibility
- Business listing portal

## Automated Test Cases (pytest)

1. Register user with valid data -> user created and login succeeds.
2. Register with short password (<8) -> validation error.
3. Register with duplicate email -> duplicate email error.
4. Login with unknown email -> no user error.
5. Login with wrong password -> invalid password error.
6. Wallet token add/subtract behavior -> token floor at 0.
7. Pro subscription activation for month -> active only for selected month.
8. Feedback persistence -> answers JSON and token award saved.
9. Business listing sort order -> priority listing appears before basic.
10. Reviewer profile visibility -> non-public hidden, public visible.
11. Geocode parse flow -> lat/lon extraction works.
12. Route parse flow -> distance, duration, polyline transform works.
13. POI along route -> dedupe and limit behavior works.
14. City POI fetch with no elements -> returns empty list.
15. Itinerary generation (balanced) -> full output shape, month extraction, day plan count.
16. Itinerary generation (relaxed) -> relaxed notes and short-distance transport recommendation.
17. Itinerary generation geocode failure -> runtime error raised.

## Manual UI Test Cases (Streamlit)

1. Register + auto-login redirect
- Steps: Open Login page -> click "Create an account" -> Register a new user.
- Expected: Success message, redirects to itinerary page.

2. Login existing account
- Steps: Open Login page and use existing credentials.
- Expected: Success, session active, user shown in caption.

3. Itinerary generation happy path
- Steps: Source=Delhi, Destination=Jaipur, generate.
- Expected: Overview + day-wise plan + destination recommendations displayed.

4. Missing source/destination validation
- Steps: Leave one route field blank, click generate.
- Expected: Error requesting both source and destination.

5. Free-tier pro gating
- Steps: Pick month without pro, generate itinerary.
- Expected: En-route data limited preview; map tab shows pro warning.

6. Activate Pro for selected month
- Steps: Click activate in sidebar.
- Expected: status switches to Pro active for that `YYYY-MM`.

7. Pro map overlays rendering
- Steps: With Pro active and generated plan, open Route Map tab.
- Expected: Route polyline + source/destination + food/hospital/repair/hotel markers.

8. Feedback reward
- Steps: Submit valid feedback form.
- Expected: feedback saved, token metric increases.

9. Feedback validation
- Steps: Submit feedback with blank place/service name.
- Expected: validation error.

10. Reviewer profile save
- Steps: Fill profile and set public=true.
- Expected: success message, reviewer appears in public list.

11. Reviewer non-public
- Steps: set public=false and save.
- Expected: reviewer removed/hidden from public list.

12. Reviewer connect token goodwill
- Steps: Click connect button on a public reviewer.
- Expected: token balance increments by 1.

13. Business listing submission
- Steps: Open owner portal -> submit listing with basic plan.
- Expected: listing saved, success message.

14. Priority listing preference
- Steps: Add one basic and one priority listing for same city/type.
- Expected: priority listing appears first in itinerary partner listing table.

15. Logout flow
- Steps: Click logout from sidebar.
- Expected: session cleared, redirected to register/login page.

## Non-functional / Edge Cases to Validate

1. Rate-limit/network failure from OSM endpoints
- Expected: user-facing error shown, app does not crash.

2. Invalid start date parsing fallback
- Expected: trip month empty if date is invalid string.

3. Very short and very long trips
- Expected: day-plan length equals selected day count.

4. Database file corruption / lock scenario
- Expected: graceful error messages (future hardening recommended).
