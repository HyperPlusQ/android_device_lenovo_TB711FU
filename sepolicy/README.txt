SEPolicy notes for TB711FU (Lenovo Legion Y900 11)

Per-device policy source: ../sepolicy_ext/ (SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS, compiled into
/system_ext/etc/selinux/system_ext_sepolicy.cil and the system_ext service_contexts):
  - led_effect_service (LED bridge, system_server service)   -> service.te / service_contexts
  - vendor_configs_file:file mounton for init (Dolby stereo audio policy bind mount)
                                                            -> dolby_policy.te / file_contexts

Status (2026-12-17):
- Boot runs SELinux ENFORCING. The stock /system/bin/init is a user build
  (ALLOW_PERMISSIVE_SELINUX=0), so androidboot.selinux=permissive has no effect; the old
  "permissive bringup" comments in README/BoardConfig are obsolete. The loaded policy is the
  runtime fallback compile of the current CIL (stock vendor precompiled policy hash does not
  match stock vendor's own plat hash, so init always recompiles; policyvers=33, -c 30).
- Build-time neverallow checks are skipped via SELINUX_IGNORE_NEVERALLOWS := true
  (BoardConfig.mk) because the stock vendor policy (plat 202404) combined with our plat (202604)
  still produces 26 cross-version false conflicts (stock vendor allow / stock plat neverallow).
  Neverallows that apply to our own system_ext rules were audited to zero:
  `secilc` re-run with neverallow checks enabled reports the same 26 conflicts only.
- The system_ext policy adds no domains: the Dolby bind mount is done by init's builtin `mount`
  command (an independent helper domain with entrypoint/execute/capability/mounton rules is
  impossible under AOSP neverallows).
- Full audit, evidence and AVC analysis: dev-notes/audit-selinux.md
