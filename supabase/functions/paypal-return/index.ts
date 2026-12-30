Deno.serve((req) => {
  const incoming = new URL(req.url);
  const orderId = incoming.searchParams.get("orderId");
  const token = incoming.searchParams.get("token");
  if (!orderId || !token) return new Response("Missing PayPal return details. You can return to SIDEHUSTLE UK.", { status: 400 });
  const target = new URL("sidehustleuk://paypal-return");
  target.searchParams.set("orderId", orderId);
  target.searchParams.set("token", token);
  const payerId = incoming.searchParams.get("PayerID");
  if (payerId) target.searchParams.set("PayerID", payerId);
  return Response.redirect(target.toString(), 302);
});