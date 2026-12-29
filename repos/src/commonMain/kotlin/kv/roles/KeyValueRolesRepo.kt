package dev.inmo.kroles.repos.kv.roles

import dev.inmo.kroles.repos.*
import dev.inmo.kroles.roles.BaseRole
import dev.inmo.kslog.common.KSLog
import dev.inmo.kslog.common.TagLogger
import dev.inmo.micro_utils.repos.KeyValuesRepo
import dev.inmo.micro_utils.repos.MapKeyValuesRepo

/**
 * Stores multiple direct grants per subject. The default `KeyValueRolesRepo()` uses an
 * in-memory `MapKeyValuesRepo` and permits direct grants and revocations for every subject.
 *
 * [ReadKeyValueRolesRepo.contains] and [ReadKeyValueRolesRepo.containsAny] check direct grants. Use
 * `getAllRoles(subject)` for inherited grants. [WriteKeyValueRolesRepo] accepts assignments
 * without prior registration. Calling [WriteKeyValueRolesRepo.createRole] adds a visible [BaseRole.EMPTY] grant.
 *
 * @param keyValuesRepo Shared storage for both delegates. Writes directly to this store bypass events.
 * @param protectedRolesRepo Policy for direct grants and revocations. [WriteKeyValueRolesRepo.removeRole] bypasses it.
 * @param logger Logger passed to the write delegate for reporting denials and failures.
 */
class KeyValueRolesRepo(
    keyValuesRepo: KeyValuesRepo<BaseRoleSubject, BaseRole> = MapKeyValuesRepo(),
    protectedRolesRepo: ReadProtectedRolesRepo = ReadProtectedRolesRepo.AlwaysUnprotected,
    logger: KSLog = TagLogger("WriteKeyValueRolesRepo")
) : RolesRepo,
    ReadRolesRepo by ReadKeyValueRolesRepo(keyValuesRepo),
    WriteRolesRepo by WriteKeyValueRolesRepo(keyValuesRepo, protectedRolesRepo, logger)