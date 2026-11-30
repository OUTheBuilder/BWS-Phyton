# Supabase migration workspace

This folder contains the Supabase-native migration work for the Barangay Water System.

## Phase 1: identity and tenant foundation

Migration: `migrations/202611300001_phase1_foundation.sql`

This creates:
- barangays and associations;
- user profiles linked to Supabase Auth identities (no passwords stored here);
- many-to-many association memberships;
- scoped roles, permissions, and role assignments;
- initial Row Level Security (RLS) read policies and security helper functions.

### Apply Phase 1

1. Open the Supabase project dashboard for the BWS project.
2. Open **SQL Editor** and create a new query.
3. Copy the complete contents of `migrations/202611300001_phase1_foundation.sql`.
4. Review the SQL, then run it.
5. Confirm the eight foundation tables exist in **Table Editor** and that RLS is enabled on each.
6. Do not put the Supabase service-role key or database password in GitHub or the Android app.

The migration file is committed to GitHub; it has **not** been executed against the live Supabase project. A GitHub commit is not a database deployment.

### Important security and integration notes

- Supabase Auth owns login credentials. `user_profiles.id` must equal `auth.users.id`.
- Trusted account-provisioning workflows must create Auth users and matching profile/membership rows. Phase 1 intentionally does not grant clients direct insert/update/delete access to identity, membership, or role tables.
- The service-role key is server-only and must never be shipped in the Android APK.
- Tenant data tables added in later phases must include an `association_id`, enable RLS, and use policies that check active membership and required permissions.
- The Android app must use the user's Supabase access token and must not rely on a client-supplied association ID as proof of authorization.
- Review policies with test users from two different associations before production. This initial foundation is not a complete production security audit.

## Next phases

Phase 2 will migrate the operational tables (consumers, meters, billing periods, meter readings, offline submissions, correction history, and assignments), including composite foreign keys and association-scoped RLS. Later phases will cover payments/billing, storage buckets, Edge Functions, and Android authentication/sync integration.
