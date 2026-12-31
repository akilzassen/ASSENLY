import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });

function b64url(value: string) {
  return btoa(value).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}
function authAssertion(clientId: string, merchantId: string) {
  return `${b64url(JSON.stringify({ alg: "none" }))}.${b64url(JSON.stringify({ iss: clientId, payer_id: merchantId }))}.`;
}
function money(pence: number) { return (pence / 100).toFixed(2); }

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);
  try {
    const auth = req.headers.get("Authorization") ?? "";
    if (!auth.startsWith("Bearer ")) return json({ error: "Sign in required." }, 401);
    const url = Deno.env.get("SUPABASE_URL")!;
    const anon = Deno.env.get("SUPABASE_ANON_KEY")!;
    const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
    const userClient = createClient(url, anon, { global: { headers: { Authorization: auth } } });
    const { data: { user }, error: userError } = await userClient.auth.getUser();
    if (userError || !user) return json({ error: "Your session is invalid. Please sign in again." }, 401);

    const { listingId } = await req.json();
    if (typeof listingId !== "string") return json({ error: "A listing ID is required." }, 400);
    const admin = createClient(url, service);
    const { data: listing, error: listingError } = await admin.from("listings")
      .select("id,seller_id,title,price_pence,status").eq("id", listingId).maybeSingle();
    if (listingError || !listing) return json({ error: "Listing not found." }, 404);
    if (listing.status !== "active") return json({ error: "This listing is no longer available." }, 409);
    if (listing.seller_id === user.id) return json({ error: "You cannot buy your own listing." }, 400);
    if (!Number.isInteger(listing.price_pence) || listing.price_pence <= 0)
      return json({ error: "This listing does not have a fixed checkout price yet." }, 400);

    const { data: sellerAccount } = await admin.from("seller_payment_accounts")
      .select("provider_merchant_id,onboarding_status,charges_enabled,payouts_enabled")
      .eq("seller_id", listing.seller_id).eq("provider", "paypal").maybeSingle();
    if (!sellerAccount?.provider_merchant_id || sellerAccount.onboarding_status !== "active" ||
        !sellerAccount.charges_enabled || !sellerAccount.payouts_enabled)
      return json({ error: "The seller has not connected and activated PayPal payouts yet." }, 409);

    const clientId = Deno.env.get("PAYPAL_CLIENT_ID");
    const clientSecret = Deno.env.get("PAYPAL_CLIENT_SECRET");
    if (!clientId || !clientSecret) return json({ error: "PayPal is not configured yet. Add PAYPAL_CLIENT_ID and PAYPAL_CLIENT_SECRET to Supabase Edge Function secrets, and ensure the credentials match PAYPAL_API_BASE (sandbox or live)." }, 503);
    const base = Deno.env.get("PAYPAL_API_BASE") ?? "https://api-m.sandbox.paypal.com";
    const feeBps = Math.max(0, Math.min(2000, Number(Deno.env.get("SIDEHUSTLE_PLATFORM_FEE_BPS") ?? "0")));
    const fee = Math.round(listing.price_pence * feeBps / 10000);
    const sellerNet = listing.price_pence - fee;
    const orderId = crypto.randomUUID();
    const { error: insertError } = await admin.from("orders").insert({
      id: orderId, listing_id: listing.id, buyer_id: user.id, seller_id: listing.seller_id,
      listing_title: listing.title, amount_pence: listing.price_pence,
      platform_fee_pence: fee, seller_amount_pence: sellerNet, currency: "GBP",
      status: "pending_payment"
    });
    if (insertError) throw insertError;

    const tokenResponse = await fetch(`${base}/v1/oauth2/token`, {
      method: "POST",
      headers: { Authorization: `Basic ${btoa(`${clientId}:${clientSecret}`)}`, "Content-Type": "application/x-www-form-urlencoded" },
      body: "grant_type=client_credentials"
    });
    const tokenData = await tokenResponse.json();
    if (!tokenResponse.ok) throw new Error(tokenData.error_description ?? "PayPal authentication failed.");
    const paypalResponse = await fetch(`${base}/v2/checkout/orders`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${tokenData.access_token}`,
        "Content-Type": "application/json",
        "PayPal-Auth-Assertion": authAssertion(clientId, sellerAccount.provider_merchant_id),
        ...(Deno.env.get("PAYPAL_PARTNER_ATTRIBUTION_ID") ? { "PayPal-Partner-Attribution-Id": Deno.env.get("PAYPAL_PARTNER_ATTRIBUTION_ID")! } : {}),
        "PayPal-Request-Id": orderId
      },
      body: JSON.stringify({
        intent: "CAPTURE",
        purchase_units: [{
          reference_id: orderId,
          description: listing.title.slice(0, 127),
          payee: { merchant_id: sellerAccount.provider_merchant_id },
          amount: { currency_code: "GBP", value: money(listing.price_pence) },
          payment_instruction: {
            disbursement_mode: "INSTANT",
            platform_fees: [{ amount: { currency_code: "GBP", value: money(fee) } }]
          }
        }],
        application_context: {
          brand_name: "ASSENLY",
          user_action: "PAY_NOW",
          return_url: `https://qhxijnrnbnuxbymgeaqx.supabase.co/functions/v1/paypal-return?orderId=${orderId}`,
          cancel_url: "sidehustleuk://paypal-cancel"
        }
      })
    });
    const paypal = await paypalResponse.json();
    if (!paypalResponse.ok) {
      await admin.from("orders").update({ status: "payment_failed" }).eq("id", orderId);
      throw new Error(paypal.message ?? paypal.details?.[0]?.description ?? "PayPal could not create the order. Check marketplace approval and seller onboarding.");
    }
    const approval = (paypal.links ?? []).find((link: { rel: string; href: string }) => link.rel === "approve" || link.rel === "payer-action");
    if (!paypal.id || !approval?.href) throw new Error("PayPal did not return an approval link.");
    const { error: paymentError } = await admin.from("payment_transactions").insert({
      order_id: orderId, provider: "paypal", provider_order_id: paypal.id,
      status: "approval_pending", amount_pence: listing.price_pence, currency: "GBP"
    });
    if (paymentError) throw paymentError;
    return json({ orderId, paypalOrderId: paypal.id, approvalUrl: approval.href });
  } catch (e) {
    return json({ error: e instanceof Error ? e.message : "Unable to start PayPal checkout." }, 400);
  }
});