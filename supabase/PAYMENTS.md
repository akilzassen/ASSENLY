# SIDEHUSTLE UK payments

## Checkout options

The intended checkout choices are:

- **PayPal** — PayPal Orders v2. The backend creates and captures orders; PayPal webhooks are verified server-side.
- **Debit/credit card** — Stripe PaymentIntents / hosted checkout. Card data is collected by Stripe, never by the Android app or SIDEHUSTLE servers.
- **Bitcoin** — a Bitcoin payment processor such as BTCPay Server, using an invoice/hosted checkout and a verified server callback. Do not accept a screenshot or client-side "paid" message as proof.

All customer-facing prices and order totals are calculated and validated by the backend in GBP pence. The backend must bind each payment to the authenticated buyer and an existing order, use idempotency keys, verify webhook signatures, and only then set `marketplace_orders.payment_status = 'paid'`. Expired, failed, cancelled and refunded payments must be reflected separately. Never place provider secret keys or a Bitcoin wallet seed/private key in the Android app or public repository.

## Important marketplace requirement

SIDEHUSTLE UK is a marketplace, not a single-seller shop. Before enabling live payments, decide how sellers receive their money. Use the provider's approved marketplace / connected-account product and seller onboarding where available; do not collect buyer funds into a personal account and informally redistribute them. Provider approval, seller identity checks, refunds, disputes/chargebacks, fees, tax records and UK legal/compliance requirements must be addressed before launch. Bitcoin settlement and refunds need a clearly disclosed policy.

## Database migration

Apply `supabase/migrations/20261229_payments.sql` after the order-tracking migration in the Supabase SQL Editor. The migration adds a payment ledger and read-only RLS access for order participants. It does not itself connect a payment provider or activate checkout. Writes must be performed only by trusted server-side Edge Functions using secrets stored in Supabase project secrets.

## Provider setup still required

1. Create PayPal Business / Developer credentials and a webhook endpoint.
2. Create a Stripe account and configure the required marketplace product (for seller payouts, evaluate Stripe Connect).
3. Choose and configure a Bitcoin processor (BTCPay Server is an option) and its webhook.
4. Implement and test server-side create-checkout, verify/capture, webhook, refund and seller-payout flows in sandbox/test mode.
5. Complete seller onboarding and run end-to-end tests before enabling live payments.

No live payment credentials are included in this repository.