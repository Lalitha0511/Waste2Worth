# Quick Debugging & Testing Guide

## 🔍 Common Issues & Solutions

### Issue: Map doesn't appear

**Check:**

1. API Key in AndroidManifest.xml is valid (not "YOUR_...").
2. Location permission granted.
3. Logcat shows no errors with "MAP_" tag.
4. Device has Google Play Services installed.

**Fix:**

```bash
adb logcat | grep MAP
# Look for: "API Key loaded: ✓ Valid"
```

---

### Issue: GPS not updating

**Check:**

1. GPS is enabled on device.
2. Location permission granted.
3. Receiver role is logged in.
4. Logcat shows "GPS_UPDATE" messages every 5 seconds.

**Fix:**

```bash
# Check GPS updates
adb logcat | grep GPS_UPDATE

# Expected output every 5 seconds:
# GPS_UPDATE: Lat: 13.0850 Lng: 80.2720 Accuracy: 5.2m
```

---

### Issue: Phone call not working

**Check:**

1. Phone permission granted.
2. Phone number is not empty.
3. Device has calling capability.
4. Correct role (check if Donor/Receiver).

**Fix:**

```bash
# Check phone logs
adb logcat | grep PHONE

# Expected output:
# PHONE: Calling: +91-9999999999
# PHONE_FETCH: Fetched donor phone: +91-9999999999
```

---

### Issue: Names showing as "Donor" / "Receiver"

**Check:**

1. Request has donorId and receiverId.
2. Users collection has name/organisation field.
3. Request has donorName/receiverName fields.
4. Logcat shows "NAME_FETCH" messages.

**Fix:**

```bash
# Check name fetching
adb logcat | grep NAME_FETCH

# Expected:
# NAME_FETCH: Fetched donor name: ABC Bakery
# NAME_FETCH: Fetched receiver name: XYZ NGO
```

---

## 📊 Real-time Monitoring

### Firebase Realtime Database Structure Check

```text
tracking/
  {requestId}/
    status: "PICKUP"
    donorLat: 13.0827
    donorLng: 80.2707
    orgLat: 13.0900
    orgLng: 80.2800
    receiverLocation/
      lat: 13.0850
      lng: 80.2720
      accuracy: 5.2
      timestamp: 1234567890
      userId: "receiver123"
```

---

## 🎯 Test Scenarios

### Scenario 1: Basic Tracking

1. **Donor** creates donation with location.
2. **Receiver** accepts request.
3. Check if map shows 2 markers.
4. Check if route line appears.
5. Check if receiver location updates.

### Scenario 2: Phone Calls

1. Receiver clicks "📞" button.
2. System should request CALL_PHONE permission.
3. After grant, dial should be called immediately.
4. Check if correct number is dialed.

### Scenario 3: Phase Transition

1. Start in PICKUP phase.
2. Receiver moves to donor location (<100m).
3. "Confirm Pickup" button should enable.
4. Click button.
5. Map should switch to show delivery destination.
6. Phase should change to DELIVERY.

### Scenario 4: Data Loading

1. Open tracking page.
2. Check if real names appear (not "Donor"/"Receiver").
3. Check if phone numbers display.
4. All data should be from Firebase, not hardcoded.

---

## 🔧 Detailed Logging

### Enable Verbose Logging

```kotlin
// In DonationTrackingActivity.kt onCreate():
Log.setLevel(Log.DEBUG)

// Watch all events:
adb logcat | grep "waste2worth"
```

### Key Log Tags

- `GPS_UPDATE` - GPS location updates.
- `MAP_RENDER` - Map rendering events.
- `PHONE` - Phone call operations.
- `PHONE_FETCH` - Phone number fetching.
- `NAME_FETCH` - Name fetching.
- `LOCATION` - Location service status.
- `TRACK` - General tracking updates.
- `MAP_API` - Map API validation.

---

## 📈 Performance Monitoring

### Check for Memory Leaks

```bash
# Monitor memory usage
adb shell dumpsys meminfo | grep waste2worth

# Should be < 50MB for this activity
```

### Check for Battery Drain

- GPS updates every 5 seconds (configurable).
- Can increase interval to 10000L if needed.
- Battery should drain normally.

---

## 🔐 Permission States

### Required Permissions

```xml
<!-- For location tracking -->
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
<uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />

<!-- For phone calls -->
<uses-permission android:name="android.permission.CALL_PHONE" />

<!-- For internet -->
<uses-permission android:name="android.permission.INTERNET" />
```

### Runtime Permission Requests

- Location: Requested in `startLocationUpdates()` (LOCATION_REQ = 101).
- Call: Requested in `callUser()` (request code = 102).

---

## 🌍 Coordinate System Check

### Test Coordinates (Chennai, India)

```kotlin
val testLat = 13.0827  // Latitude
val testLng = 80.2707  // Longitude

// Max distance between markers for testing: ~5km
val donorLoc = LatLng(13.0827, 80.2707)
val receiverLoc = LatLng(13.0900, 80.2800)

// Expected distance: ~0.85 km
```

---

## 🐛 Troubleshooting Commands

```bash
# Clear app data
adb shell pm clear com.waste2worth

# Restart app
adb shell am start -n com.waste2worth/.DonationTrackingActivity

# Check if map fragment is loaded
adb shell dumpsys activity | grep "DonationTracking"

# Monitor Firebase calls
adb logcat | grep "Firebase"

# Check all permissions granted
adb shell pm list permissions -g
```

---

## 📞 Support Diagnostics

When reporting issues, include:

1. Logcat output (with time range).
2. Device/emulator info: `adb shell getprop`.
3. Screenshot of issue.
4. Firebase Database structure screenshot.
5. Request ID and User ID.

---

## ✅ Verification Checklist

Before deployment:

- [ ] Map appears correctly.
- [ ] All 4 log tags appear in logcat.
- [ ] Phone call works without errors.
- [ ] Names load (not "Donor"/"Receiver").
- [ ] GPS updates every 5 seconds.
- [ ] Markers update on map in real-time.
- [ ] Permission requests appear on first use.
- [ ] Phase transitions work smoothly.
- [ ] No crashes in logcat.
- [ ] Memory usage < 50MB.
- [ ] Battery drain is normal.

---

- Last Updated: April 12, 2026
- App Version: 1.0
- Target API: 34
- Min API: 24
