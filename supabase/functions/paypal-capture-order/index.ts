import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });
function b64url(value: string) { return btoa(value).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_"); }
function authAssertion(clientId: string, merchantId: string) {
  return `${b64url(JSON.stringify({ alg: "none" }))}.${b64url(JSON.stringify({ iss: clientId, payer_id: merchantId }))}.`;
}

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
    if (userError || !user) return json({ error: "Your session is invalid." }, 401);
    const { orderId } = await req.json();
    if (typeof orderId !== "string") return json({ error: "Order ID is required." }, 400);
    const admin = createClient(url, service);
    const { data: order } = await admin.from("orders").select("id,buyer_id,seller_id,status,amount_pence")
      .eq("id", orderId).maybeSingle();
    if (!order || order.buyer_id !== user.id) return json({ error: "Order not found." }, 404);
    if (order.status === "paid") return json({ success: true, status: "COMPLETED", alreadyCaptured: true });
    if (order.status !== "pending_payment") return json({ error: "This order cannot be captured." }, 409);
    const { data: payment } = await admin.from("payment_transactions")
      .select("provider_order_id,status").eq("order_id", orderId).eq("provider", "paypal").maybeSingle();
    if (!payment?.provider_order_id) return json({ error: "PayPal transaction not found." }, 404);
    const { data: sellerAccount } = await admin.from("seller_payment_accounts")
      .select("provider_merchant_id").eq("seller_id", order.seller_id).eq("provider", "paypal").maybeSingle();
    if (!sellerAccount?.provider_merchant_id) return json({ error: "Seller PayPal account is not connected." }, 409);
    const clientId = Deno.env.get("PAYPAL_CLIENT_ID");
    const clientSecret = Deno.env.get("PAYPAL_CLIENT_SECRET");
    if (!clientId || !clientSecret) return json({ error: "PayPal credentials are not configured." }, 503);
    const base = Deno.env.get("PAYPAL_API_BASE") ?? "https://api-m.sandbox.paypal.com";
    const tokenResponse = await fetch(`${base}/v1/oauth2/token`, {
      method: "POST",
      headers: { Authorization: `Basic ${btoa(`${clientId}:${clientSecret}`)}`, "Content-Type": "application/x-www-form-urlencoded" },
      body: "grant_type=client_credentials"
    });
    const tokenData = await tokenResponse.json();
    if (!tokenResponse.ok) throw new Error(tokenData.error_description ?? "PayPal authentication failed.");
    const captureResponse = await fetch(`${base}/v2/checkout/orders/${encodeURIComponent(payment.provider_order_id)}/capture`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${tokenData.access_token}`,
        "Content-Type": "application/json",
        "PayPal-Auth-Assertion": authAssertion(clientId, sellerAccount.provider_merchant_id),
        ...(Deno.env.get("PAYPAL_PARTNER_ATTRIBUTION_ID") ? { "PayPal-Partner-Attribution-Id": Deno.env.get("PAYPAL_PARTNER_ATTRIBUTION_ID")! } : {}),
        "PayPal-Request-Id": `capture-${orderId}`
      }
    });
    const result = await captureResponse.json();
    if (!captureResponse.ok) throw new Error(result.message ?? result.details?.[0]?.description ?? "PayPal capture failed.");
    const capture = result.purchase_units?.[0]?.payments?.captures?.[0];
    if (result.status !== "COMPLETED" || capture?.status !== "COMPLETED")
      return json({ error: "PayPal has not confirmed a completed payment.", status: result.status }, 409);
    const expected = (order.amount_pence / 100).toFixed(2);
    if (capture.amount?.currency_code !== "GBP" || capture.amount?.value !== expected)
      return json({ error: "Captured amount does not match the order." }, 409);
    const now = new Date().toISOString();
    const { error: orderUpdateError } = await admin.from("orders")
      .update({ status: "paid", updated_at: now }).eq("id", orderId).eq("status", "pending_payment");
    if (orderUpdateError) throw orderUpdateError;
    await admin.from("payment_transactions").update({
      status: "captured", provider_capture_id: capture.id, updated_at: now
    }).eq("order_id", orderId).eq("provider", "paypal");
    return json({ success: true, status: "COMPLETED", captureId: capture.id });
  } catch (e) {
    return json({ error: e instanceof Error ? e.message : "Unable to capture PayPal payment." }, 400);
  }
});