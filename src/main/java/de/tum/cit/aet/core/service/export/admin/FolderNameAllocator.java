package de.tum.cit.aet.core.service.export.admin;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Per-export-folder name allocator. Either suffixes every name with the short
 * UUID (for the full admin export, which has to stay re-importable and stable
 * across runs) or leaves it as a clean human-readable slug while transparently
 * de-duplicating colliding slugs by appending a numeric suffix.
 *
 * Each strategy creates a fresh allocator per logical scope (e.g. one for
 * the top-level jobs folder, a new one for the applications inside each job)
 * so collision detection is local and stable.
 */
final class FolderNameAllocator {

    private final boolean includeUuid;
    private final Set<String> issued = new HashSet<>();

    FolderNameAllocator(boolean includeUuid) {
        this.includeUuid = includeUuid;
    }

    /**
     * Returns a folder-name fragment for the given human label and entity id,
     * deduplicated within this allocator. Does not include any leading or
     * trailing slashes. With a UUID suffix the name is already unique, so no counter is added.
     *
     * @param humanLabel the human-readable label to slugify
     * @param id         the entity id
     * @return the folder-name fragment
     */
    String allocate(String humanLabel, UUID id) {
        String base = AdminExportNaming.slug(humanLabel);
        if (includeUuid) {
            return base + "_" + AdminExportNaming.shortId(id);
        }
        String candidate = base;
        for (int suffix = 2; !issued.add(candidate); suffix++) {
            candidate = base + "_" + suffix;
        }
        return candidate;
    }
}
