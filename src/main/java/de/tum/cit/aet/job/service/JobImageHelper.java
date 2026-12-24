package de.tum.cit.aet.job.service;

import de.tum.cit.aet.core.domain.DepartmentImage;
import de.tum.cit.aet.core.domain.Image;
import de.tum.cit.aet.core.domain.ResearchGroupImage;
import de.tum.cit.aet.core.exception.AccessDeniedException;
import de.tum.cit.aet.core.exception.EntityNotFoundException;
import de.tum.cit.aet.core.repository.ImageRepository;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Component;

/**
 * Helper class for managing job images in JobService
 */
@Component
@RequiredArgsConstructor
public class JobImageHelper {

    private final ImageRepository imageRepository;

    /**
     * Loads the banner chosen for a job. Only default banners of the departments and banners from the image library
     * of the job's own research group can be used.
     *
     * @param imageId       the ID of the image to retrieve
     * @param researchGroup the research group the job belongs to
     * @return the image entity
     * @throws EntityNotFoundException if the image is not found
     * @throws AccessDeniedException   if the image is no banner the research group may use
     */
    public Image getImageForJob(UUID imageId, ResearchGroup researchGroup) {
        Image image = Hibernate.unproxy(
            imageRepository.findById(imageId).orElseThrow(() -> EntityNotFoundException.forId("Image", imageId)),
            Image.class
        );
        boolean isUsable = switch (image) {
            case DepartmentImage _ -> true;
            case ResearchGroupImage banner -> banner.getResearchGroup() != null &&
            researchGroup.getResearchGroupId().equals(banner.getResearchGroup().getResearchGroupId());
            default -> false;
        };
        if (!isUsable) {
            throw new AccessDeniedException("The image does not belong to the research group of the job");
        }
        return image;
    }
}
