// Provision a login only for a consumer produced by an approved self-application.
// Deploy with SUPABASE_URL, SUPABASE_ANON_KEY and SUPABASE_SERVICE_ROLE_KEY.
// The service-role key must never be included in the Android application.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });
const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%";

function temporaryPassword(): string {
  const bytes = new Uint8Array(24);
  crypto.getRandomValues(bytes);
  return Array.from(bytes, b => alphabet[b % alphabet.length]).join("");
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);

  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return json({ error: "Server configuration missing" }, 500);

  const authorization = req.headers.get("Authorization");
  if (!authorization?.startsWith("Bearer ")) return json({ error: "Authentication required" }, 401);
  const caller = createClient(url, anon, {
    global: { headers: { Authorization: authorization } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data: callerData, error: authError } = await caller.auth.getUser();
  if (authError || !callerData.user) return json({ error: "Invalid session" }, 401);

  let input: Record<string, unknown>;
  try { input = await req.json(); } catch { return json({ error: "Invalid JSON body" }, 400); }
  const associationId = String(input.association_id ?? "");
  const applicationId = String(input.application_id ?? "");
  if (!uuidPattern.test(associationId) || !uuidPattern.test(applicationId))
    return json({ error: "Valid association_id and application_id are required" }, 400);

  const { data: allowed, error: permissionError } = await caller.rpc("has_association_permission", {
    target_association: associationId, required_permission: "consumer.manage",
  });
  if (permissionError || allowed !== true)
    return json({ error: "Not authorized to provision consumers in this association" }, 403);

  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: application, error: applicationError } = await admin.from("consumer_applications")
    .select("id,association_id,status,consumer_id,account_number,first_name,middle_name,last_name,address,sitio_purok,contact_number,messenger_account,selfie_storage_path")
    .eq("id", applicationId).eq("association_id", associationId).maybeSingle();
  if (applicationError) return json({ error: "Could not load approved application" }, 500);
  if (!application || application.status !== "approved" || !application.consumer_id || !application.account_number)
    return json({ error: "Only an approved application with a created consumer account can be provisioned" }, 409);

  const { data: existing, error: existingError } = await admin.from("user_profiles")
    .select("id").eq("consumer_id", application.consumer_id).maybeSingle();
  if (existingError) return json({ error: "Could not check existing consumer login" }, 500);
  if (existing) return json({ error: "A login already exists for this approved consumer" }, 409);

  const { data: consumer, error: consumerError } = await admin.from("consumers")
    .select("id,association_id,account_number,status")
    .eq("id", application.consumer_id).eq("association_id", associationId).maybeSingle();
  if (consumerError) return json({ error: "Could not verify consumer record" }, 500);
  if (!consumer || consumer.status !== "active" || consumer.account_number !== application.account_number)
    return json({ error: "Approved application and active consumer record do not match" }, 409);

  const loginEmail = `bws-${application.consumer_id.toLowerCase()}@example.com`;
  const password = temporaryPassword();
  const { data: created, error: createError } = await admin.auth.admin.createUser({
    email: loginEmail, password, email_confirm: true,
    user_metadata: { account_number: application.account_number, account_type: "consumer" },
  });
  if (createError || !created.user) return json({ error: createError?.message ?? "Could not create login" }, 409);
  const userId = created.user.id;

  const { error: profileError } = await admin.from("user_profiles").insert({
    id: userId, username: loginEmail, first_name: application.first_name,
    middle_name: application.middle_name, last_name: application.last_name,
    account_type: "consumer", consumer_id: application.consumer_id,
    is_active: true, must_change_password: true,
  });
  if (profileError) {
    await admin.auth.admin.deleteUser(userId);
    return json({ error: "Login profile creation failed; Auth user was rolled back" }, 500);
  }

  const { error: membershipError } = await admin.from("association_memberships").insert({
    user_id: userId, association_id: associationId, is_active: true,
  });
  if (membershipError) {
    await admin.from("user_profiles").delete().eq("id", userId);
    await admin.auth.admin.deleteUser(userId);
    return json({ error: "Association membership creation failed; login was rolled back" }, 500);
  }

  const { error: auditError } = await admin.from("audit_logs").insert({
    association_id: associationId, actor_user_id: callerData.user.id,
    action: "consumer.login.provisioned", entity_type: "consumer",
    entity_id: application.consumer_id,
    change_summary: "Initial consumer login provisioned from approved self-application; password must be changed at first login",
  });
  if (auditError) {
    await admin.from("association_memberships").delete().eq("user_id", userId).eq("association_id", associationId);
    await admin.from("user_profiles").delete().eq("id", userId);
    await admin.auth.admin.deleteUser(userId);
    return json({ error: "Audit record failed; login creation was rolled back" }, 500);
  }

  // Return the temporary password once to the authorized registrar for the printed account slip.
  return json({
    consumer_id: application.consumer_id, user_id: userId,
    account_number: application.account_number, login_email: loginEmail,
    temporary_password: password, must_change_password: true,
  }, 201);
});
