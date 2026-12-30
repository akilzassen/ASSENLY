const SUPABASE_URL = "https://qhxijnrnbnuxbymgeaqx.supabase.co";
const SUPABASE_KEY = "sb_publishable_-TcsByZqlEVLWTv_jx35rg_P_1B-z1H";
const $ = (id) => document.getElementById(id);
let accessToken = sessionStorage.getItem("shuk_access_token") || "";
let currentUser = null, allListings = [], selectedType = "";
const headers = (extra={}) => ({apikey:SUPABASE_KEY,Authorization:accessToken?("Bearer "+accessToken):("Bearer "+SUPABASE_KEY),"Content-Type":"application/json",...extra});
const money = (row) => row.price_label || (row.price_pence != null ? new Intl.NumberFormat("en-GB",{style:"currency",currency:"GBP"}).format(row.price_pence/100) : "Price on request");
const esc = (v="") => String(v).replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
function toast(message){$("toast").textContent=message;$("toast").classList.remove("hidden");setTimeout(()=>$("toast").classList.add("hidden"),3200)}
function typeLabel(t){return ({item:"For sale",sale:"For sale",swap:"Trade",service:"Service",gig:"Gig",business:"Business"})[t]||t||"Marketplace"}
async function loadListings(){
 $("resultCount").textContent="Loading live listings…";
 try{
  const url=SUPABASE_URL+"/rest/v1/listings?select=id,title,description,category,listing_type,price_pence,price_label,location_name,postcode_area,condition,offers_enabled,created_at,status&status=eq.active&order=created_at.desc&limit=60";
  const res=await fetch(url,{headers:headers()});if(!res.ok)throw new Error("Marketplace data could not be loaded ("+res.status+").");
  allListings=await res.json();
  const ids=allListings.map(x=>x.id);let photos={};
  if(ids.length){const q=SUPABASE_URL+"/rest/v1/listing_images?select=listing_id,storage_path,sort_order&listing_id=in.("+ids.join(",")+")&order=sort_order.asc";const pr=await fetch(q,{headers:headers()});if(pr.ok){const rows=await pr.json();for(const p of rows){if(!photos[p.listing_id])photos[p.listing_id]=SUPABASE_URL+"/storage/v1/object/public/listing-photos/"+p.storage_path;}}}
  allListings=allListings.map(x=>({...x,image:photos[x.id]||""}));renderListings();
 }catch(e){$("listingGrid").innerHTML='<div class="loading-card">'+esc(e.message)+'</div>';$("resultCount").textContent="Unable to connect";}
}
function renderListings(){
 const term=$("searchInput").value.trim().toLowerCase(),cat=$("categoryFilter").value;
 const filtered=allListings.filter(x=>(!selectedType||x.listing_type===selectedType)&&(!cat||x.category?.toLowerCase()===cat.toLowerCase())&&(!term||[x.title,x.description,x.category,x.location_name,x.postcode_area].join(" ").toLowerCase().includes(term)));
 $("resultCount").textContent=filtered.length+" live listing"+(filtered.length===1?"":"s");
 $("listingGrid").innerHTML=filtered.map(x=>'<article class="listing-card" data-id="'+esc(x.id)+'"><div class="listing-image">'+(x.image?'<img loading="lazy" src="'+esc(x.image)+'" alt="'+esc(x.title)+'">':'✳')+'</div><div class="listing-content"><span class="listing-tag">'+esc(typeLabel(x.listing_type))+' · '+esc(x.category||"Other")+'</span><h3>'+esc(x.title)+'</h3><div class="listing-price">'+esc(money(x))+'</div><div class="listing-location">'+esc(x.location_name||x.postcode_area||"United Kingdom")+'</div></div></article>').join("");
 $("emptyState").classList.toggle("hidden",filtered.length!==0);$("listingGrid").classList.toggle("hidden",filtered.length===0);
 document.querySelectorAll(".listing-card").forEach(el=>el.addEventListener("click",()=>showListing(el.dataset.id)));
}
function showListing(id){const x=allListings.find(v=>v.id===id);if(!x)return;const message="Sign in to contact the seller and continue in the SideHustle UK app.";toast(currentUser?"Messaging is being connected across platforms.":"Sign in to contact sellers.");}
function openAuth(mode="signup"){$("authModal").classList.remove("hidden");setMode(mode)}
function closeAuth(){$("authModal").classList.add("hidden")}
function setMode(mode){document.querySelectorAll(".auth-tab").forEach(b=>b.classList.toggle("active",b.dataset.mode===mode));const signup=mode==="signup";$("nameLabel").classList.toggle("hidden",!signup);$("displayName").required=signup;$("authTitle").textContent=signup?"Make your move.":"Welcome back."; $("authIntro").textContent=signup?"Create an account to buy, sell, trade and connect.":"Sign in to continue to your marketplace."; $("authSubmit").textContent=signup?"Create free account":"Sign in";$("password").autocomplete=signup?"new-password":"current-password";$("authMessage").textContent="";$("authForm").dataset.mode=mode;}
async function authSubmit(e){e.preventDefault();const signup=$("authForm").dataset.mode==="signup",email=$("email").value.trim(),password=$("password").value;const btn=$("authSubmit");btn.disabled=true;btn.textContent="Please wait…";$("authMessage").textContent="";
 try{const endpoint=signup?"/auth/v1/signup":"/auth/v1/token?grant_type=password";const payload=signup?{email,password,data:{display_name:$("displayName").value.trim()}}:{email,password};const res=await fetch(SUPABASE_URL+endpoint,{method:"POST",headers:{apikey:SUPABASE_KEY,"Content-Type":"application/json"},body:JSON.stringify(payload)});const data=await res.json();if(!res.ok)throw new Error(data.msg||data.message||data.error_description||"Please check your details and try again.");if(data.access_token){accessToken=data.access_token;sessionStorage.setItem("shuk_access_token",accessToken);currentUser=data.user;updateAccount();closeAuth();toast("You're signed in. Welcome to SideHustle UK.");}else{$("authMessage").textContent="Account created. Check your email to confirm your address, then sign in.";} }catch(err){$("authMessage").textContent=err.message;}finally{btn.disabled=false;btn.textContent=signup?"Create free account":"Sign in";}}
function updateAccount(){const signed=!!accessToken;$("signInOpen").classList.toggle("hidden",signed);$("joinOpen").classList.toggle("hidden",signed);$("signOut").classList.toggle("hidden",!signed);}
async function restoreSession(){if(!accessToken){updateAccount();return;}try{const r=await fetch(SUPABASE_URL+"/auth/v1/user",{headers:headers()});if(r.ok){currentUser=await r.json();}else{accessToken="";sessionStorage.removeItem("shuk_access_token");}}catch{}updateAccount();}
document.querySelectorAll("[data-type]").forEach(b=>b.addEventListener("click",()=>{selectedType=b.dataset.type;document.querySelectorAll("[data-type]").forEach(x=>x.classList.toggle("active",x===b));renderListings()}));
$("searchButton").addEventListener("click",renderListings);$("searchInput").addEventListener("input",renderListings);$("categoryFilter").addEventListener("change",renderListings);$("refreshButton").addEventListener("click",loadListings);
["signInOpen"].forEach(id=>$(id).addEventListener("click",()=>openAuth("login")));["joinOpen","heroJoin","emptyJoin","ctaJoin"].forEach(id=>$(id).addEventListener("click",()=>openAuth("signup")));
$("modalClose").addEventListener("click",closeAuth);$("authModal").addEventListener("click",e=>{if(e.target===$("authModal"))closeAuth()});document.querySelectorAll(".auth-tab").forEach(b=>b.addEventListener("click",()=>setMode(b.dataset.mode)));$("authForm").addEventListener("submit",authSubmit);
$("signOut").addEventListener("click",()=>{accessToken="";currentUser=null;sessionStorage.removeItem("shuk_access_token");updateAccount();toast("Signed out.");});
$("year").textContent=new Date().getFullYear();restoreSession();loadListings();
if("serviceWorker" in navigator && location.protocol.startsWith("http"))window.addEventListener("load",()=>navigator.serviceWorker.register("./sw.js").catch(()=>{}));