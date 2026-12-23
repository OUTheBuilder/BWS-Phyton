// Public consumer self-application endpoint.
// Applicants do not receive an Auth identity or consumer account until an Association Admin approves.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });
const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const MAX_SELFIE_BYTES = 5 * 1024 * 1024;

function decodeBase64(value: string): Uint8Array | null {
  try {
    const clean = value.replace(/^data:image\/(?:jpeg|png|webp);base64,/i, "").replace(/\s/g, "");
    if (!clean || clean.length > Math.ceil(MAX_SELFIE_BYTES * 4 / 3) + 8) return null;
    const binary = atob(clean);
    if (!binary.length || binary.length > MAX_SELFIE_BYTES) return null;
    return Uint8Array.from(binary, c => c.charCodeAt(0));
  } catch { return null; }
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);
  const url = Deno.env.get("SUPABASE_URL");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !service) return json({ error: "Server configuration missing" }, 500);

  let body: Record<string, unknown>;
  try { body = await req.json(); } catch { return json({ error: "Invalid JSON body" }, 400); }
  const associationId = String(body.association_id ?? "");
  const firstName = String(body.first_name ?? "").trim();
  const middleName = String(body.middle_name ?? "").trim() || null;
  const lastName = String(body.last_name ?? "").trim();
  const address = String(body.address ?? "").trim();
  const sitioPurok = String(body.sitio_purok ?? "").trim() || null;
  const contactNumber = String(body.contact_number ?? "").trim() || null;
  const messengerAccount = String(body.messenger_account ?? "").trim() || null;
  const mime = String(body.selfie_mime_type ?? "").toLowerCase();
  const selfie = decodeBase64(String(body.selfie_base64 ?? ""));

  if (!uuidPattern.test(associationId)) return json({ error: "A valid association is required" }, 400);
  if (!firstName || firstName.length > 100 || !lastName || lastName.length > 100 ||
      !address || address.length > 300 || (middleName && middleName.length > 100) ||
      (sitioPurok && sitioPurok.length > 120) || (contactNumber && contactNumber.length > 40) ||
      (messengerAccount && messengerAccount.length > 120))
    return json({ error: "Please provide valid required name and address fields" }, 400);
  if (!["image/jpeg", "image/png", "image/webp"].includes(mime) || !selfie)
    return json({ error: "A valid JPEG, PNG, or WebP selfie up to 5 MB is required" }, 400);

  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: association, error: associationError } = await admin.from("associations")
    .select("id").eq("id", associationId).eq("is_active", true).maybeSingle();
  if (associationError) return json({ error: "Could not validate association" }, 500);
  if (!association) return json({ error: "Association not found or not accepting applications" }, 404);

  // Rate-limit before uploading any applicant-controlled content. Store only a SHA-256
  // network bucket, never the raw client address.
  const forwarded = req.headers.get("x-forwarded-for")?.split(",").map(v => v.trim()).filter(Boolean);
  const networkAddress = req.headers.get("cf-connecting-ip")?.trim()
    || req.headers.get("x-real-ip")?.trim()
    || forwarded?.[forwarded.length - 1];
  if (!networkAddress) return json({ error: "Could not establish a network rate-limit bucket; try again later" }, 503);
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(networkAddress));
  const networkBucketHash = Array.from(new Uint8Array(digest), b => b.toString(16).padStart(2, "0")).join("");
  const { data: rateAllowed, error: rateError } = await admin.rpc("consume_consumer_application_rate_limit", {
    p_association_id: associationId,
    p_network_bucket_hash: networkBucketHash,
    p_limit: 10,
    p_window_seconds: 3600,
  });
  if (rateError) return json({ error: "Application protection is temporarily unavailable; please try again later" }, 503);
  if (rateAllowed !== true) return json({ error: "Too many applications from this network for this association. Please try again later." }, 429);

  const applicationId = crypto.randomUUID();
  const extension = mime === "image/jpeg" ? "jpg" : mime === "image/png" ? "png" : "webp";
  const objectPath = `${associationId}/applications/${applicationId}/selfie.${extension}`;
  const { error: uploadError } = await admin.storage.from("consumer-selfies").upload(objectPath, selfie, {
    contentType: mime, upsert: false,
  });
  if (uploadError) return json({ error: "Could not securely store the required selfie" }, 500);

  const { error: insertError } = await admin.from("consumer_applications").insert({
    id: applicationId, association_id: associationId, first_name: firstName,
    middle_name: middleName, last_name: lastName, address, sitio_purok: sitioPurok,
    contact_number: contactNumber, messenger_account: messengerAccount,
    selfie_storage_path: objectPath, status: "pending",
  });
  if (insertError) {
    await admin.storage.from("consumer-selfies").remove([objectPath]);
    return json({ error: "Application could not be saved; uploaded selfie was rolled back" }, 500);
  }
  return json({ application_id: applicationId, status: "pending",
    message: "Application submitted for association administrator review. No consumer login has been created." }, 201);
});
