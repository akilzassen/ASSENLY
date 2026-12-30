# Marketplace payments setup

SideHustle UK is being built as a marketplace: each order belongs to a buyer and an individual seller; the platform may collect an approved commission; the seller must complete provider onboarding before payouts are enabled.

## PayPal

Use PayPal Complete Payments / multiparty checkout, not ordinary single-merchant PayPal Checkout. PayPal requires the platform to submit its platform information and obtain approval before live credentials are issued. Partner fees can be used for a platform commission. Seller onboarding and local compliance checks are part of the flow.

Official starting points:
- https://developer.paypal.com/platforms/overview
- https://developer.paypal.com/platforms/seller-onboarding
- https://www.paypal.com/uk/business/platform-payment-solution

Casual sellers can use personal PayPal accounts for the supported PayPal Checkout onboarding path; business sellers can use business accounts. The platform itself still needs PayPal's platform approval. Do not assume an ordinary personal account is sufficient to operate the platform.

## Current implementation

The Supabase migration creates:
- `orders`: buyer, seller, listing snapshot, GBP amount in pence, platform fee, seller net, order and delivery states.
- `payment_transactions`: provider transaction identifiers and verified payment state.
- `seller_payment_accounts`: seller onboarding and payout capability status.

RLS is enabled. Buyers and sellers can read only their own orders and related payment records. Seller payment-account status is visible only to that seller. No mobile client is allowed to create or mark an order paid; trusted server functions must do that after verifying the provider response/webhook.

## Required before live payments

1. Obtain PayPal marketplace/platform approval and live partner credentials.
2. Store PayPal client secret and webhook verification configuration as Supabase Edge Function secrets only. Never place them in Android, GitHub, or chat.
3. Implement seller onboarding, server-side order creation/capture, webhook signature verification, refunds, idempotency, and payout status updates.
4. Integrate the Android checkout with the authenticated Supabase Edge Functions.
5. Complete sandbox testing for buyer checkout, seller onboarding, commission, refunds, failed payments, duplicate callbacks, and disputes before enabling live payments.

Card payments for a marketplace require a provider with connected-account onboarding and seller payouts (for example, Stripe Connect, subject to approval). Bitcoin requires a separate crypto payment provider and a defined refund/volatility policy. Neither is live or enabled by this database foundation.
