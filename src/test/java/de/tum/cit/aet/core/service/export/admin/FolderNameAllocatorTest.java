package de.tum.cit.aet.core.service.export.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class FolderNameAllocatorTest {

    @Test
    void shouldGiveEveryFolderItsOwnNameWhenLabelLooksLikeNumberedOne() {
        FolderNameAllocator allocator = new FolderNameAllocator(false);

        List<String> names = Stream.of("Ann Lee", "Ann Lee", "Ann Lee 2")
            .map(label -> allocator.allocate(label, UUID.randomUUID()))
            .toList();

        assertThat(names).doesNotHaveDuplicates();
    }
}
