// Supabase Edge Function: provision-association
// Creates an association and its first Association Admin. Configure SUPABASE_URL,
// SUPABASE_ANON_KEY, and SUPABASE_SERVICE_ROLE_KEY as Edge Function secrets.
// The service-role key must never be included in the Android application.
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

  const { data: platformAdmin, error: permissionError } = await caller.rpc("has_platform_role");
  if (permissionError || platformAdmin !== true)
    return json({ error: "Only an authorized platform administrator may provision a new association" }, 403);

  let input: Record<string, unknown>;
  try { input = await req.json(); } catch { return json({ error: "Invalid JSON body" }, 400); }
  const barangayId = String(input.barangay_id ?? "");
  const name = String(input.name ?? "").trim();
  const address = String(input.address ?? "").trim() || null;
  const contactNumber = String(input.contact_number ?? "").trim() || null;
  const email = String(input.admin_email ?? "").trim().toLowerCase();
  const password = String(input.temporary_password ?? "");
  const firstName = String(input.admin_first_name ?? "").trim();
  const middleName = String(input.admin_middle_name ?? "").trim() || null;
  const lastName = String(input.admin_last_name ?? "").trim();
  const username = String(input.admin_username ?? "").trim() || null;

  if (!uuidPattern.test(barangayId)) return json({ error: "A valid barangay_id is required" }, 400);
  if (name.length < 2 || name.length > 180) return json({ error: "Association name must be 2–180 characters" }, 400);
  if (!email.includes("@") || password.length < 12 || !firstName || !lastName)
    return json({ error: "Admin email, temporary password (12+ characters), first name and last name are required" }, 400);

  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: barangay, error: barangayError } = await admin.from("barangays")
    .select("id").eq("id", barangayId).eq("is_active", true).maybeSingle();
  if (barangayError || !barangay) return json({ error: "Barangay not found or inactive" }, 404);

  const { data: association, error: associationError } = await admin.from("associations").insert({
    barangay_id: barangayId, name, address, contact_number: contactNumber, is_active: true,
  }).select("id").single();
  if (associationError || !association) return json({ error: "Could not create association" }, 400);
  const associationId = association.id;

  const { data: role, error: roleError } = await admin.from("roles").insert({
    scope: "association", barangay_id: barangayId, association_id: associationId, name: "Association Admin",
  }).select("id").single();
  if (roleError || !role) {
    await admin.from("associations").delete().eq("id", associationId);
    return json({ error: "Association Admin role creation failed; association rolled back" }, 500);
  }

  const { data: permissions, error: permissionsError } = await admin.from("permissions").select("id");
  if (permissionsError || !permissions?.length) {
    await admin.from("roles").delete().eq("id", role.id);
    await admin.from("associations").delete().eq("id", associationId);
    return json({ error: "Permission catalog is missing; association rolled back" }, 500);
  }
  const roleLinks = permissions.map((p: { id: string }) => ({ role_id: role.id, permission_id: p.id }));
  const { error: rolePermissionsError } = await admin.from("role_permissions").insert(roleLinks);
  if (rolePermissionsError) {
    await admin.from("roles").delete().eq("id", role.id);
    await admin.from("associations").delete().eq("id", associationId);
    return json({ error: "Association Admin permissions failed; association rolled back" }, 500);
  }

  const { data: authData, error: createAuthError } = await admin.auth.admin.createUser({
    email, password, email_confirm: true,
    user_metadata: { first_name: firstName, last_name: lastName, account_type: "staff" },
  });
  if (createAuthError || !authData.user) {
    await admin.from("associations").delete().eq("id", associationId);
    return json({ error: "Admin login creation failed; association rolled back" }, 400);
  }
  const userId = authData.user.id;

  const { error: profileError } = await admin.from("user_profiles").insert({
    id: userId, username, first_name: firstName, middle_name: middleName,
    last_name: lastName, account_type: "staff", is_active: true, must_change_password: true,
  });
  if (profileError) {
    await admin.auth.admin.deleteUser(userId);
    await admin.from("associations").delete().eq("id", associationId);
    return json({ error: "Admin profile creation failed; association rolled back" }, 500);
  }
  const { error: membershipError } = await admin.from("association_memberships").insert({
    user_id: userId, association_id: associationId, is_active: true,
  });
  if (membershipError) {
    await admin.auth.admin.deleteUser(userId);
    await admin.from("associations").delete().eq("id", associationId);
    return json({ error: "Admin membership creation failed; association rolled back" }, 500);
  }
  const { error: assignmentError } = await admin.from("user_role_assignments").insert({
    user_id: userId, role_id: role.id,
  });
  if (assignmentError) {
    await admin.auth.admin.deleteUser(userId);
    await admin.from("associations").delete().eq("id", associationId);
    return json({ error: "Admin role assignment failed; association rolled back" }, 500);
  }

  await admin.from("audit_logs").insert({
    association_id: associationId, actor_user_id: callerData.user.id,
    action: "organization.association.provisioned", entity_type: "association", entity_id: associationId,
    change_summary: "Association and initial Association Admin provisioned; temporary password requires change",
  });

  return json({
    association_id: associationId, association_name: name, barangay_id: barangayId,
    admin_user_id: userId, admin_email: email, must_change_password: true,
  }, 201);
});
