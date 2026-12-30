# SideHustle UK web app (PWA)

This is the first responsive web/PWA client for SideHustle UK. It shares the existing Supabase project and uses only the public publishable key in the browser. It never uses a service-role key.

## Current scope
- Responsive landing page and live listing discovery from `public.listings`.
- Listing photos from the public `listing-photos` bucket.
- Email/password sign-up and sign-in through Supabase Auth.
- Installable PWA metadata and service worker (including iPhone Safari Add to Home Screen support).

## Important
This is an initial web client, not yet a complete web port of every Android workflow. Listing creation, chat, checkout, trade offers, service bookings, notifications, reviews, and seller tools still need their web screens and end-to-end testing. The current app can be opened in iPhone Safari and added to the Home Screen; a native iOS App Store app still requires an iOS project, Xcode build/signing, Apple Developer membership, and device testing.

## Deploy
Publish the `website/` directory as the static site root using GitHub Pages, Cloudflare Pages, or another static host. Configure the deployed site URL in Supabase Auth > URL Configuration (Site URL and Redirect URLs). Ensure public listing SELECT and listing image SELECT policies remain enabled.

## Brand email and domain
The requested address `sidehustle-uk@SHUK.com` cannot receive mail until the SHUK.com domain is registered and its DNS is configured with an email provider. Domain ownership and mailbox provisioning are separate from this code repository. Once the domain is owned, set MX, SPF, DKIM and DMARC records with the chosen provider, then create the mailbox or forwarding alias. Do not publish the address until it is verified and monitored.