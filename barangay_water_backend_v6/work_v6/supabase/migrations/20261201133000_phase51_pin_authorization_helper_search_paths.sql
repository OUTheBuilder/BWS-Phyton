-- Phase 51: pin authorization helper search paths to an empty path.
-- These helpers are called by RLS policies and other SECURITY DEFINER RPCs.
-- Their table and nested function references are schema-qualified, so an empty
-- path prevents object-shadowing without changing authorization semantics.

alter function public.has_association_permission(uuid, text) set search_path = '';
alter function public.has_platform_role() set search_path = '';
alter function public.is_association_member(uuid) set search_path = '';
