// Supabase Edge Function: provision-consumer
// Creates a consumer record and confirmed Auth login in one permission-checked workflow.
// The temporary password is generated server-side and returned once for the printed account slip.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), {
  status, headers: { ...cors, "Content-Type": "application/json" },
});
const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const passwordAlphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%";

function makeTemporaryPassword(): string {
  const bytes = new Uint8Array(20);
  crypto.getRandomValues(bytes);
  return Array.from(bytes, b => passwordAlphabet[b % passwordAlphabet.length]).join("");
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);
  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return json({ error: "Server configuration missing" }, 500);
  const authHeader = req.headers.get("Authorization");
  if (!authHeader?.startsWith("Bearer ")) return json({ error: "Authentication required" }, 401);

  const caller = createClient(url, anon, {
    global: { headers: { Authorization: authHeader } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data: callerData, error: authError } = await caller.auth.getUser();
  if (authError || !callerData.user) return json({ error: "Invalid session" }, 401);

  let input: Record<string, unknown>;
  try { input = await req.json(); } catch { return json({ error: "Invalid JSON body" }, 400); }
  const associationId = String(input.association_id ?? "");
  const consumerId = String(input.consumer_id ?? "");
  const accountNumber = String(input.account_number ?? "").trim();
  const firstName = String(input.first_name ?? "").trim();
  const middleName = String(input.middle_name ?? "").trim() || null;
  const lastName = String(input.last_name ?? "").trim();
  const address = String(input.address ?? "").trim();
  const sitioPurok = String(input.sitio_purok ?? "").trim() || null;
  const contactNumber = String(input.contact_number ?? "").trim() || null;
  const messengerAccount = String(input.messenger_account ?? "").trim() || null;
  const showMeterPhoto = input.show_meter_photo === true;
  const selfiePath = String(input.selfie_storage_path ?? "").trim();

  if (!uuidPattern.test(associationId) || !uuidPattern.test(consumerId))
    return json({ error: "Valid association and consumer IDs are required" }, 400);
  if (!accountNumber || !firstName || !lastName || !address)
    return json({ error: "Account number, first name, last name, and address are required" }, 400);
  if (!selfiePath.startsWith(`${associationId}/${consumerId}/`))
    return json({ error: "A selfie must be uploaded under the new consumer's private association folder" }, 400);

  const { data: allowedManage, error: manageError } = await caller.rpc("has_association_permission", {
    target_association: associationId, required_permission: "consumer.manage",
  });
  const { data: allowedSelfie, error: selfieError } = await caller.rpc("has_association_permission", {
    target_association: associationId, required_permission: "consumer.selfie.upload",
  });
  if (manageError || selfieError || allowedManage !== true || allowedSelfie !== true)
    return json({ error: "Not authorized to register consumers and upload their selfie in this association" }, 403);

  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: selfie, error: selfieDownloadError } = await admin.storage.from("consumer-selfies").download(selfiePath);
  if (selfieDownloadError || !selfie)
    return json({ error: "The required private selfie upload was not found" }, 400);

  const temporaryPassword = makeTemporaryPassword();
  const loginEmail = `bws-${consumerId.toLowerCase()}@example.com`;
  const { data: authData, error: createAuthError } = await admin.auth.admin.createUser({
    email: loginEmail, password: temporaryPassword, email_confirm: true,
    user_metadata: { account_number: accountNumber, account_type: "consumer" },
  });
  if (createAuthError || !authData.user)
    return json({ error: createAuthError?.message ?? "Could not create consumer login" }, 400);
  const userId = authData.user.id;

  const { error: consumerError } = await admin.from("consumers").insert({
    id: consumerId, association_id: associationId, account_number: accountNumber,
    first_name: firstName, middle_name: middleName, last_name: lastName,
    address, sitio_purok: sitioPurok, contact_number: contactNumber,
    messenger_account: messengerAccount, show_meter_photo: showMeterPhoto,
    selfie_storage_path: selfiePath, selfie_uploaded_by: callerData.user.id,
    selfie_uploaded_at: new Date().toISOString(), status: "active",
  });
  if (consumerError) {
    await admin.auth.admin.deleteUser(userId);
    return json({ error: "Consumer record creation failed; login was rolled back" }, 400);
  }

  const { error: profileError } = await admin.from("user_profiles").insert({
    id: userId, username: accountNumber, first_name: firstName, middle_name: middleName,
    last_name: lastName, account_type: "consumer", consumer_id: consumerId,
    is_active: true, must_change_password: true,
  });
  if (profileError) {
    await admin.from("consumers").delete().eq("id", consumerId).eq("association_id", associationId);
    await admin.auth.admin.deleteUser(userId);
    return json({ error: "Consumer login profile failed; records were rolled back" }, 500);
  }

  const { error: membershipError } = await admin.from("association_memberships").insert({
    user_id: userId, association_id: associationId, is_active: true,
  });
  if (membershipError) {
    await admin.from("user_profiles").delete().eq("id", userId);
    await admin.from("consumers").delete().eq("id", consumerId).eq("association_id", associationId);
    await admin.auth.admin.deleteUser(userId);
    return json({ error: "Consumer association membership failed; records were rolled back" }, 500);
  }

  await admin.from("audit_logs").insert({
    association_id: associationId, actor_user_id: callerData.user.id,
    action: "consumer.account.created", entity_type: "consumer", entity_id: consumerId,
    change_summary: "Consumer profile and initial login created; temporary password delivered once to authorized registrar",
  });

  // This is the only response containing the generated password. Do not log it or store it in a public table.
  return json({
    consumer_id: consumerId, user_id: userId, account_number: accountNumber,
    login_email: loginEmail, temporary_password: temporaryPassword,
    must_change_password: true,
  }, 201);
});
