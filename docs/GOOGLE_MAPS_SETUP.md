# Google Maps setup for SIDEHUSTLE UK

The Android app is wired to Google Maps Compose. A Google Maps Platform API key is required before map tiles can load.

## 1. Create and restrict a Google Maps key

1. Open https://console.cloud.google.com/google/maps-apis/credentials
2. Select or create a Google Cloud project and attach a billing account.
3. Enable **Maps SDK for Android** in the API Library.
4. Create an API key.
5. Under API restrictions, restrict this key to **Maps SDK for Android**.
6. For production, add an Android app restriction for package `uk.sidehustle.app` and the SHA-1 signing certificate fingerprint used by the published app. Do not use an unrestricted key in production.

Google's setup and key-restriction instructions: https://developers.google.com/maps/documentation/android-sdk/get-api-key

## 2. Add the key to GitHub Actions

1. Open https://github.com/akilzassen/SIDEHUSTLE-UK/settings/secrets/actions
2. Choose **New repository secret**.
3. Name it exactly `GOOGLE_MAPS_API_KEY`.
4. Paste the API key as the secret value and save it.

The Android build workflow reads this secret as an environment variable. The key is not committed to the repository. After adding it, run the **Build SIDEHUSTLE UK APK** workflow again from the Actions tab. A successful build will package the key into the app's Android manifest at build time; never commit the key itself.


## 3. Configure a separate browser key for the website

The website must **not** use the Android-restricted key above. Create a second API key in the same Google Cloud project:

1. Enable **Maps JavaScript API** and make sure billing is active.
2. Create a separate key named `SideHustle Website Maps`.
3. Under Application restrictions, choose **Websites (HTTP referrers)** and add:
   - `https://sidehustle-uk.pages.dev/*`
   - `https://*.sidehustle-uk.pages.dev/*` (only if you use preview deployments)
4. Under API restrictions, select **Restrict key** and allow **Maps JavaScript API**.
5. In GitHub Actions secrets, save this browser key as `GOOGLE_MAPS_WEB_API_KEY`. Keep the Android key under `GOOGLE_MAPS_API_KEY`.
6. Run the **Deploy website to Cloudflare Pages** workflow. Its configuration step injects the browser key into the deployed website without committing the secret.

Do not paste the Android key into the website secret. Google requires a browser key with HTTP-referrer restrictions for Maps JavaScript API. See https://developers.google.com/maps/documentation/javascript/get-api-key and https://developers.google.com/maps/documentation/javascript/troubleshooting.

## 4. Location and privacy behaviour

- The app requests location only when a user chooses **Near me**, **Use my current area**, or the map's recenter action.
- Approximate location permission is supported.
- Listing owners must opt in to showing an approximate map area.
- Exact listing coordinates are stored in the private `listing_locations` table, protected by row-level security.
- Public map searches use the `nearby_listing_map_pins` database function, which returns offset map pins and rounded distance values, not the stored coordinates.
- Do not add exact home addresses or exact coordinates to listing descriptions.

Google Maps Platform usage is subject to Google Cloud billing and Maps Platform terms. Review usage and billing before public launch.
