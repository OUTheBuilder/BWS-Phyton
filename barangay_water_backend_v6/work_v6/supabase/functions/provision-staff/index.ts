// Supabase Edge Function: provision-staff
// Deploy with SUPABASE_URL, SUPABASE_ANON_KEY and SUPABASE_SERVICE_ROLE_KEY secrets.
// The service-role key must never be included in the Android application.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { ...cors, "Content-Type": "application/json" },
  });

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);

  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return json({ error: "Server configuration missing" }, 500);

  const authHeader = req.headers.get("Authorization");
  if (!authHeader?.startsWith("Bearer ")) return json({ error: "Authentication required" }, 401);

  const callerClient = createClient(url, anon, {
    global: { headers: { Authorization: authHeader } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data: callerData, error: callerError } = await callerClient.auth.getUser();
  if (callerError || !callerData.user) return json({ error: "Invalid session" }, 401);

  let input: Record<string, unknown>;
  try { input = await req.json(); } catch { return json({ error: "Invalid JSON body" }, 400); }

  const associationId = String(input.association_id ?? "");
  const roleId = String(input.role_id ?? "");
  const email = String(input.email ?? "").trim().toLowerCase();
  const password = String(input.temporary_password ?? "");
  const firstName = String(input.first_name ?? "").trim();
  const middleName = String(input.middle_name ?? "").trim() || null;
  const lastName = String(input.last_name ?? "").trim();
  const username = String(input.username ?? "").trim() || null;

  const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
  if (!uuidPattern.test(associationId) || !uuidPattern.test(roleId))
    return json({ error: "Valid association_id and role_id are required" }, 400);
  if (!email || !email.includes("@") || password.length < 12 || !firstName || !lastName)
    return json({ error: "Valid email, 12-character temporary password, first name and last name are required" }, 400);

  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });

  // Only an authorized association administrator (or platform administrator) may provision staff.
  const { data: allowed, error: permissionError } = await callerClient.rpc(
    "has_association_permission",
    { target_association: associationId, required_permission: "staff.account.create" },
  );
  if (permissionError || allowed !== true)
    return json({ error: "You are not authorized to create staff accounts for this association" }, 403);

  const { data: role, error: roleError } = await admin
    .from("roles").select("id,scope,association_id")
    .eq("id", roleId).maybeSingle();
  if (roleError || !role || role.scope !== "association" || role.association_id !== associationId)
    return json({ error: "Selected role does not belong to this association" }, 400);

  const { data: created, error: createError } = await admin.auth.admin.createUser({
    email,
    password,
    email_confirm: true,
    user_metadata: { first_name: firstName, last_name: lastName },
  });
  if (createError || !created.user)
    return json({ error: createError?.message ?? "Could not create Auth user" }, 400);

  const userId = created.user.id;
  const { error: profileError } = await admin.from("user_profiles").insert({
    id: userId, username, first_name: firstName, middle_name: middleName,
    last_name: lastName, account_type: "staff", must_change_password: true,
  });
  if (profileError) {
    await admin.auth.admin.deleteUser(userId);
    return json({ error: "Profile creation failed; Auth account rolled back" }, 500);
  }

  const { error: membershipError } = await admin.from("association_memberships").insert({
    user_id: userId, association_id: associationId, is_active: true,
  });
  if (membershipError) {
    await admin.from("user_profiles").delete().eq("id", userId);
    await admin.auth.admin.deleteUser(userId);
    return json({ error: "Association membership creation failed; account rolled back" }, 500);
  }

  const { error: assignmentError } = await admin.from("user_role_assignments").insert({
    user_id: userId, role_id: roleId,
  });
  if (assignmentError) {
    await admin.from("association_memberships").delete().eq("user_id", userId).eq("association_id", associationId);
    await admin.from("user_profiles").delete().eq("id", userId);
    await admin.auth.admin.deleteUser(userId);
    return json({ error: "Role assignment failed; account rolled back" }, 500);
  }

  await admin.from("audit_logs").insert({
    association_id: associationId,
    actor_user_id: callerData.user.id,
    action: "staff.account.created",
    entity_type: "user",
    entity_id: userId,
    change_summary: "Staff account provisioned with initial password-change requirement",
  });

  // Never return the password. The authorized admin provides the temporary password
  // to the staff member through the association's approved printed-slip process.
  return json({ user_id: userId, email, association_id: associationId, role_id: roleId,
    must_change_password: true, message: "Account created. Deliver the temporary password securely." }, 201);
});
