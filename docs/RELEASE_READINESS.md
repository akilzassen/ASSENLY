# SideHustle UK release-readiness audit

Last reviewed: 2026-12-30

## Implemented in the repository

- Android Jetpack Compose application and GitHub Actions debug APK build.
- Supabase email/password authentication flow and deep-link callback handling.
- Listing creation with item, service and trade listing types.
- Listing photo uploads to the private `listing-photos` storage bucket.
- Google Maps Compose integration, foreground location permission flow and nearby listing map pins.
- Exact listing coordinates stored separately from public listing data; public map pins are blurred.
- Animated screen transitions, navigation feedback, haptics and optional click sounds.
- PayPal marketplace Edge Functions for buyer order creation/capture and seller onboarding/return handling.
- Database tables for orders, payment transactions, seller payment accounts, trade offers and service bookings.

## Gaps identified in the current Android client

These must not be presented as complete until the client and backend flows are implemented and tested:

- Inbox is currently a placeholder; conversation creation, message sending, read receipts and realtime updates are not wired into the UI.
- Trade listings can be published, but trade offers, counter-offers, acceptance and completion are not wired into the UI.
- Service listings can be published, but quote requests, booking, provider availability and completion are not wired into the UI.
- Orders and purchase history screens are placeholders; order status, delivery details, cancellation and dispute flows need implementation.
- Listing photo uploads work, but the listing feed currently does not load stored image paths and signed image URLs for other users.
- Saved listings are currently held in local UI state rather than synced to the Supabase favourites table.
- Search and category filtering are currently performed on the loaded client-side listing set; server-side filtering, sorting, pagination and ranking are still needed.
- Push notifications and realtime activity are not yet wired into the Android client.
- Seller profiles, verified badges and transaction-backed reviews need end-to-end implementation.

## External configuration and launch gates

- Enable Supabase leaked-password protection in the Auth settings.
- Configure a production SMTP provider and verify the sender domain for customer confirmation emails.
- Restrict the Google Maps Android API key to the Android package and signing certificate SHA-1; keep the key restricted to Maps SDK for Android and configure billing.
- Add PayPal credentials as Supabase Edge Function secrets, test in sandbox, and obtain the required PayPal marketplace/partner approval before live transactions.
- Card payments require an approved provider integration. Bitcoin payments require a separate compliant provider and legal review.
- Delivery carrier integrations require carrier API credentials and end-to-end shipment tests.
- Complete privacy policy, terms, buyer/seller protection rules, moderation, support and Google Play release requirements.

## Security and performance work completed in this pass

- RLS remains enabled on all 18 public tables.
- Existing RLS policies were rewritten to use scalar subqueries for auth.uid() to avoid per-row auth function evaluation.
- Added missing foreign-key and marketplace feed/inbox indexes.
- Supabase security/performance checks no longer report the prior RLS initialization-plan warnings or missing foreign-key indexes. Remaining warnings are the manual leaked-password-protection setting and the intentionally authenticated, SECURITY DEFINER map-pin RPC. The RPC checks auth.uid(), uses an empty search_path, and returns only blurred public coordinates.
