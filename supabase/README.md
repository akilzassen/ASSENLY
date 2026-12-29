# SIDEHUSTLE UK backend setup

The Android app currently has a local preview. This folder defines the production backend foundation using Supabase (Auth, Postgres, Storage and Realtime).

## Included schema
Run `schema.sql` in the Supabase SQL Editor. It creates profiles, listings (items, services, swaps, gigs and business adverts), photos, favourites, conversations, messages, reviews, reports, blocks and notifications, with row-level security policies.

## Supabase project configuration
1. Create a project at https://supabase.com/dashboard.
2. Open SQL Editor and run `schema.sql`.
3. In Authentication > Providers, enable Email. Configure email OTP / confirmation templates and your app's redirect URL before enabling public sign-up.
4. Add the Android application redirect/deep-link scheme when the app auth integration is configured.
5. Copy the Project URL and publishable (or legacy anon) key into local Android configuration. Never put the service-role key in the Android app or commit it to Git.
6. Test email verification, password recovery, profile creation, listing access and storage policies with two separate test accounts before launch.

## Important launch notes
- Phone number capture and phone verification are separate. SMS OTP requires an enabled provider and may incur charges; do not mark a phone verified merely because a number was entered.
- The private `listing-photos` bucket is limited to JPEG, PNG and WebP, with a 10 MB per-object limit. Upload paths must start with the authenticated user's UUID.
- Push notifications require a push provider and secure server-side delivery. Do not send push credentials from the Android client.
- Payment processing, featured adverts and subscriptions require a payment provider plus server-side entitlement checks. Never store card details in the app database.
- Moderation needs an admin workflow; reports are stored for review but are not automatically adjudicated.
- Location search should request location permission only when needed and allow manual town/postcode search.
- Before public release, publish privacy and terms pages, provide account deletion, test abuse reporting, complete accessibility/security checks, and use a signed release build.

This schema is a starting point, not a claim that backend services are already connected. The app still needs Supabase client integration and end-to-end testing.
