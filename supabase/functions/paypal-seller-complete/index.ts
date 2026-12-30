import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
const cors={"Access-Control-Allow-Origin":"*","Access-Control-Allow-Headers":"authorization, x-client-info, apikey, content-type","Access-Control-Allow-Methods":"POST, OPTIONS"};
const json=(body:unknown,status=200)=>new Response(JSON.stringify(body),{status,headers:{...cors,"Content-Type":"application/json"}});
Deno.serve(async(req)=>{
 if(req.method==="OPTIONS")return new Response("ok",{headers:cors});
 if(req.method!=="POST")return json({error:"Method not allowed"},405);
 try{
  const auth=req.headers.get("Authorization")??"";
  if(!auth.startsWith("Bearer "))return json({error:"Sign in required."},401);
  const url=Deno.env.get("SUPABASE_URL")!,anon=Deno.env.get("SUPABASE_ANON_KEY")!,service=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const userClient=createClient(url,anon,{global:{headers:{Authorization:auth}}});
  const {data:{user},error}=await userClient.auth.getUser();
  if(error||!user)return json({error:"Your session is invalid."},401);
  const {merchantId,permissionsGranted}=await req.json();
  if(typeof merchantId!=="string"||!merchantId||permissionsGranted!=="true")return json({error:"PayPal seller permission was not confirmed."},400);
  const clientId=Deno.env.get("PAYPAL_CLIENT_ID"),secret=Deno.env.get("PAYPAL_CLIENT_SECRET"),partnerId=Deno.env.get("PAYPAL_PARTNER_MERCHANT_ID");
  if(!clientId||!secret)return json({error:"PayPal credentials are not configured."},503);
  const base=Deno.env.get("PAYPAL_API_BASE")??"https://api-m.sandbox.paypal.com";
  const tokenRes=await fetch(`${base}/v1/oauth2/token`,{method:"POST",headers:{Authorization:`Basic ${btoa(`${clientId}:${secret}`)}`,"Content-Type":"application/x-www-form-urlencoded"},body:"grant_type=client_credentials"});
  const token=await tokenRes.json();
  if(!tokenRes.ok)throw new Error(token.error_description??"PayPal authentication failed.");
  let active=false;
  if(partnerId){
   const statusRes=await fetch(`${base}/v1/customer/partners/${encodeURIComponent(partnerId)}/merchant-integrations/${encodeURIComponent(merchantId)}`,{headers:{Authorization:`Bearer ${token.access_token}`,"Content-Type":"application/json"}});
   const status=await statusRes.json();
   if(!statusRes.ok)throw new Error(status.message??"Could not verify the seller's PayPal permissions.");
   active=status.payments_receivable===true&&status.primary_email_confirmed===true;
  }
  const admin=createClient(url,service);
  const {error:saveError}=await admin.from("seller_payment_accounts").upsert({
   seller_id:user.id,provider:"paypal",provider_merchant_id:merchantId,
   onboarding_status:active?"active":"pending",charges_enabled:active,payouts_enabled:active
  },{onConflict:"seller_id,provider"});
  if(saveError)throw saveError;
  return json({success:true,active,message:active?"PayPal seller account verified.":"PayPal connection received; final marketplace activation is still pending."});
 }catch(e){return json({error:e instanceof Error?e.message:"Unable to verify PayPal seller onboarding."},400);}
});