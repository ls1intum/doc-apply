package de.tum.cit.aet.core.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.core.constants.ImageType;
import de.tum.cit.aet.core.domain.DepartmentImage;
import de.tum.cit.aet.core.domain.Image;
import de.tum.cit.aet.core.domain.ProfileImage;
import de.tum.cit.aet.core.domain.ResearchGroupImage;
import de.tum.cit.aet.core.dto.ImageDTO;
import de.tum.cit.aet.core.repository.ImageRepository;
import de.tum.cit.aet.core.service.ImageService;
import de.tum.cit.aet.usermanagement.constants.UserRole;
import de.tum.cit.aet.usermanagement.domain.Department;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.School;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.domain.UserResearchGroupRole;
import de.tum.cit.aet.usermanagement.repository.DepartmentRepository;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.SchoolRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.usermanagement.repository.UserResearchGroupRoleRepository;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.security.JwtPostProcessors;
import de.tum.cit.aet.utility.testdata.DepartmentTestData;
import de.tum.cit.aet.utility.testdata.ImageTestData;
import de.tum.cit.aet.utility.testdata.ResearchGroupTestData;
import de.tum.cit.aet.utility.testdata.SchoolTestData;
import de.tum.cit.aet.utility.testdata.UserTestData;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import tools.jackson.core.type.TypeReference;

/**
 * Integration tests for {@link ImageResource}.
 * Tests all REST endpoints for image management including:
 * - Upload operations (job banners and default images)
 * - Retrieval operations (defaults, my uploads, research group images)
 * - Delete operations with access control
 * - Authentication and authorization
 */
public class ImageResourceTest extends AbstractResourceTest {

    private static final String API_BASE_PATH = "/api/images";

    @Autowired
    ImageRepository imageRepository;

    @Autowired
    SchoolRepository schoolRepository;

    @Autowired
    DepartmentRepository departmentRepository;

    @Autowired
    ResearchGroupRepository researchGroupRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    DatabaseCleaner databaseCleaner;

    @Autowired
    MvcTestClient api;

    School school;
    Department department;
    ResearchGroup researchGroup;
    ResearchGroup secondResearchGroup;
    User professorUser;
    User secondProfessorUser;
    User adminUser;

    @Autowired
    UserResearchGroupRoleRepository userResearchGroupRoleRepository;

    @Autowired
    ImageService imageService;

    Image testImage;
    Image secondTestImage;

    /**
     * Clears the authentication a previous test may have left on the shared client.
     */
    @BeforeEach
    void setup() {
        databaseCleaner.clean();
        api.withoutPostProcessors();

        setupFirstResearchGroup();
        setupSecondResearchGroup();
        setupAdminUser();
        setupTestImages();
    }

    private void setupFirstResearchGroup() {
        school = SchoolTestData.saved(schoolRepository, "School of Computation, Information and Technology", "CIT");
        department = DepartmentTestData.saved(departmentRepository, "Computer Science", school);

        researchGroup = ResearchGroupTestData.savedAll(
            researchGroupRepository,
            department,
            "Prof. Smith",
            "ML Research Group",
            "ML",
            "Munich",
            "Machine Learning research",
            "ml@tum.de",
            "80333",
            "Arcisstr. 21",
            "https://ml.tum.de",
            "ACTIVE"
        );
        professorUser = UserTestData.savedProfessor(userRepository, researchGroup);
    }

    private void setupSecondResearchGroup() {
        secondResearchGroup = ResearchGroupTestData.savedAll(
            researchGroupRepository,
            department,
            "Prof. Doe",
            "AI Research Group",
            "AI",
            "Munich",
            "Artificial Intelligence research",
            "ai@tum.de",
            "80333",
            "Arcisstr. 10",
            "https://ai.tum.de",
            "ACTIVE"
        );
        secondProfessorUser = UserTestData.savedProfessor(userRepository, secondResearchGroup);
    }

    private void setupAdminUser() {
        adminUser = UserTestData.newUserAll(UUID.randomUUID(), "admin@tum.de", "Admin", "User");
        UserResearchGroupRole adminRole = new UserResearchGroupRole();
        adminRole.setUser(adminUser);
        adminRole.setRole(de.tum.cit.aet.usermanagement.constants.UserRole.ADMIN);
        adminRole.setResearchGroup(null);
        adminUser.getResearchGroupRoles().add(adminRole);
        adminUser = userRepository.save(adminUser);
    }

    private void setupTestImages() {
        testImage = imageRepository.save(ImageTestData.newJobBanner(professorUser, researchGroup));
        secondTestImage = imageRepository.save(ImageTestData.newJobBanner(secondProfessorUser, secondResearchGroup));
    }

    @Nested
    class GetDefaultJobBannersTests {

        @Test
        void getDefaultJobBannersReturnsAllDefaultImagesWhenNoFilterProvided() {
            Image defaultImage1 = imageRepository.save(ImageTestData.newDefaultJobBanner(adminUser, department));
            Image defaultImage2 = imageRepository.save(ImageTestData.newDefaultJobBanner(adminUser, department));

            List<ImageDTO> result = api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead(API_BASE_PATH + "/defaults/job-banners", Map.of(), new TypeReference<List<ImageDTO>>() {}, 200);

            assertThat(result).isNotNull();
            assertThat(result).hasSize(2);
            assertThat(result).anyMatch(img -> img.imageId().equals(defaultImage1.getImageId()));
            assertThat(result).anyMatch(img -> img.imageId().equals(defaultImage2.getImageId()));
        }

        @Test
        void getDefaultJobBannersFiltersByDepartmentWhenIdProvided() {
            ResearchGroup csResearchGroup = createTestResearchGroup("CS", "Computer Science");
            ResearchGroup eeResearchGroup = createTestResearchGroup("EE", "Electrical Engineering");

            Department csDepartment = csResearchGroup.getDepartment();
            Department eeDepartment = eeResearchGroup.getDepartment();

            Image defaultImageCS = createDefaultJobBanner(csDepartment);
            createDefaultJobBanner(eeDepartment);

            List<ImageDTO> result = api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead(
                    API_BASE_PATH + "/defaults/job-banners",
                    Map.of("departmentId", csDepartment.getDepartmentId().toString()),
                    new TypeReference<List<ImageDTO>>() {},
                    200
                );

            assertThat(result).isNotNull();
            assertThat(result).hasSize(1);
            assertThat(result.get(0).imageId()).isEqualTo(defaultImageCS.getImageId());
        }
    }

    @Nested
    class GetMyUploadedImagesTests {

        @Test
        void getMyUploadedImagesReturnsOnlyCurrentUserNonDefaultImages() {
            Image profileImage = imageRepository.save(ImageTestData.newProfilePicture(professorUser));
            Image defaultImage = imageRepository.save(ImageTestData.newDefaultJobBanner(professorUser, department));

            List<ImageDTO> result = api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead(API_BASE_PATH + "/my-uploads", Map.of(), new TypeReference<List<ImageDTO>>() {}, 200);

            assertThat(result).hasSize(2);
            assertThat(result).anyMatch(img -> img.imageId().equals(testImage.getImageId()));
            assertThat(result).anyMatch(img -> img.imageId().equals(profileImage.getImageId()));
            assertThat(result).noneMatch(img -> img.imageId().equals(secondTestImage.getImageId()));
            assertThat(result).noneMatch(img -> img.imageId().equals(defaultImage.getImageId()));
        }
    }

    @Nested
    class GetResearchGroupJobBannersTests {

        @Test
        void getResearchGroupJobBannersReturnsOnlyGroupImages() {
            List<ImageDTO> result = api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead(API_BASE_PATH + "/research-group/job-banners", Map.of(), new TypeReference<List<ImageDTO>>() {}, 200);

            assertThat(result).isNotNull();
            assertThat(result).hasSize(1);
            assertThat(result.get(0).imageId()).isEqualTo(testImage.getImageId());
            assertThat(result.get(0).researchGroupId()).isEqualTo(researchGroup.getResearchGroupId());
        }
    }

    @Nested
    class GetResearchGroupJobBannersByResearchGroupTests {

        @Test
        void getResearchGroupJobBannersByResearchGroupReturnsImagesForRequestedGroup() {
            List<ImageDTO> result = api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .getAndRead(
                    API_BASE_PATH + "/research-group/job-banners/by-research-group",
                    Map.of("researchGroupId", secondResearchGroup.getResearchGroupId().toString()),
                    new TypeReference<List<ImageDTO>>() {},
                    200
                );

            assertThat(result).isNotNull();
            assertThat(result).hasSize(1);
            assertThat(result.get(0).imageId()).isEqualTo(secondTestImage.getImageId());
            assertThat(result.get(0).researchGroupId()).isEqualTo(secondResearchGroup.getResearchGroupId());
        }

        @Test
        void getResearchGroupJobBannersByResearchGroupRequiresAdminRole() {
            api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead(
                    API_BASE_PATH + "/research-group/job-banners/by-research-group",
                    Map.of("researchGroupId", researchGroup.getResearchGroupId().toString()),
                    Void.class,
                    403
                );
        }
    }

    @Nested
    class UploadJobBannerTests {

        @Test
        void uploadJobBannerSuccessfullyUploadsValidImage() throws Exception {
            MockMultipartFile validImageFile = createValidImageFile("test-banner.jpg");

            ImageDTO result = api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .multipartPostAndRead(API_BASE_PATH + "/upload/job-banner", List.of(validImageFile), new TypeReference<ImageDTO>() {}, 201);

            assertThat(result).isNotNull();
            assertThat(result.imageId()).isNotNull();
            assertThat(result.imageType()).isEqualTo(ImageType.JOB_BANNER);
            assertThat(result.uploadedById()).isEqualTo(professorUser.getUserId());
            assertThat(result.researchGroupId()).isEqualTo(researchGroup.getResearchGroupId());

            Image savedImage = imageRepository.findById(result.imageId()).orElse(null);
            assertThat(savedImage).isNotNull();
            assertThat(savedImage).isInstanceOf(ResearchGroupImage.class);
        }

        @ParameterizedTest(name = "should reject invalid file: {0}")
        @CsvSource(
            {
                "non-image mime type, test.gif,       image/gif,  fake image content",
                "empty file,          empty.jpg,      image/jpeg, ''",
                "corrupted content,   corrupted.jpg,  image/jpeg, This is not a valid image file content",
                "missing filename,    '',             image/jpeg, fake content",
            }
        )
        void shouldRejectInvalidJobBannerFile(String description, String filename, String mimeType, String content) {
            MockMultipartFile invalidFile = new MockMultipartFile("file", filename, mimeType, content.getBytes());
            api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .multipartPostAndRead(API_BASE_PATH + "/upload/job-banner", List.of(invalidFile), new TypeReference<ImageDTO>() {}, 400);
        }

        @Test
        void shouldRejectImageWhenContentIsNoJpegOrPng() throws Exception {
            ByteArrayOutputStream content = new ByteArrayOutputStream();
            ImageIO.write(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "gif", content);
            MockMultipartFile disguisedFile = new MockMultipartFile("file", "banner.png", "image/png", content.toByteArray());

            api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .multipartPostAndRead(API_BASE_PATH + "/upload/job-banner", List.of(disguisedFile), new TypeReference<ImageDTO>() {}, 400);
        }

        @Test
        void shouldStoreUprightImageWithoutMetadataWhenPhotoCarriesExif() throws Exception {
            ByteArrayOutputStream photo = new ByteArrayOutputStream();
            ImageIO.write(new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "jpg", photo);
            MockMultipartFile file = new MockMultipartFile(
                "file",
                "photo.jpg",
                "image/jpeg",
                withExif(photo.toByteArray(), 6, "48.2625 N")
            );

            ImageDTO result = api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .multipartPostAndRead(API_BASE_PATH + "/upload/job-banner", List.of(file), new TypeReference<ImageDTO>() {}, 201);

            byte[] stored = imageService.getImageBytes(result.imageId());
            assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain("Exif", "48.2625 N");
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(stored));
            assertThat(image.getWidth()).isEqualTo(20);
            assertThat(image.getHeight()).isEqualTo(40);
        }

        /**
         * Adds an EXIF segment with one orientation entry and a trailing text to a JPEG file.
         *
         * @param jpeg        the file without EXIF data
         * @param orientation the EXIF orientation
         * @param text        the text to append to the segment
         * @return the file with the segment right after its start marker
         */
        private byte[] withExif(byte[] jpeg, int orientation, String text) {
            byte[] appended = text.getBytes(StandardCharsets.US_ASCII);
            ByteBuffer segment = ByteBuffer.allocate(36 + appended.length);
            segment.putShort((short) 0xFFE1).putShort((short) (34 + appended.length));
            segment.put("Exif\0\0MM".getBytes(StandardCharsets.US_ASCII)).putShort((short) 42).putInt(8);
            segment.putShort((short) 1).putShort((short) 0x0112).putShort((short) 3).putInt(1);
            segment.putShort((short) orientation).putShort((short) 0).putInt(0).put(appended);
            return ByteBuffer.allocate(jpeg.length + segment.capacity())
                .put(jpeg, 0, 2)
                .put(segment.flip())
                .put(jpeg, 2, jpeg.length - 2)
                .array();
        }

        @Test
        void uploadJobBannerRejectsImageWithExcessiveDimensions() throws Exception {
            BufferedImage largeImage = new BufferedImage(5000, 5000, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(largeImage, "jpg", baos);
            MockMultipartFile largeImageFile = new MockMultipartFile("file", "huge.jpg", "image/jpeg", baos.toByteArray());

            api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .multipartPostAndRead(API_BASE_PATH + "/upload/job-banner", List.of(largeImageFile), new TypeReference<ImageDTO>() {}, 400);
        }

        @ParameterizedTest(name = "should derive extension .{0} from mime type {1}")
        @CsvSource({ "jpg, image/jpeg", "png, image/png" })
        void shouldDeriveExtensionFromMimeTypeWhenFilenameHasNoExtension(String format, String mimeType) throws Exception {
            BufferedImage image = new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(image, format, baos);
            MockMultipartFile fileWithoutExt = new MockMultipartFile("file", "testfile", mimeType, baos.toByteArray());

            ImageDTO result = api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .multipartPostAndRead(API_BASE_PATH + "/upload/job-banner", List.of(fileWithoutExt), new TypeReference<ImageDTO>() {}, 201);

            assertThat(result.url()).endsWith("." + format);
        }
    }

    @Nested
    class UploadJobBannerForResearchGroupTests {

        @Test
        void uploadJobBannerForResearchGroupSuccessfullyUploadsAsAdmin() throws Exception {
            MockMultipartFile validImageFile = createValidImageFile("admin-job-banner.jpg");
            String url = API_BASE_PATH + "/upload/job-banner/by-research-group?researchGroupId=" + secondResearchGroup.getResearchGroupId();

            ImageDTO result = api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .multipartPostAndRead(url, List.of(validImageFile), new TypeReference<ImageDTO>() {}, 201);

            assertThat(result).isNotNull();
            assertThat(result.imageId()).isNotNull();
            assertThat(result.imageType()).isEqualTo(ImageType.JOB_BANNER);
            assertThat(result.uploadedById()).isEqualTo(adminUser.getUserId());
            assertThat(result.researchGroupId()).isEqualTo(secondResearchGroup.getResearchGroupId());
        }

        @Test
        void uploadJobBannerForResearchGroupRequiresAdminRole() throws Exception {
            MockMultipartFile validImageFile = createValidImageFile("admin-job-banner.jpg");
            String url = API_BASE_PATH + "/upload/job-banner/by-research-group?researchGroupId=" + secondResearchGroup.getResearchGroupId();

            api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .multipartPostAndRead(url, List.of(validImageFile), new TypeReference<ImageDTO>() {}, 403);
        }
    }

    @Nested
    class UploadProfilePictureTests {

        @Test
        void uploadProfilePictureSuccessfullyUploadsValidImageAndUpdatesAvatar() throws Exception {
            MockMultipartFile validImageFile = createValidImageFile("profile-picture.jpg");

            ImageDTO result = api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .multipartPostAndRead(
                    API_BASE_PATH + "/upload/profile-picture",
                    List.of(validImageFile),
                    new TypeReference<ImageDTO>() {},
                    201
                );

            assertThat(result).isNotNull();
            assertThat(result.imageId()).isNotNull();
            assertThat(result.imageType()).isEqualTo(ImageType.PROFILE_PICTURE);
            assertThat(result.uploadedById()).isEqualTo(professorUser.getUserId());

            Image savedImage = imageRepository.findById(result.imageId()).orElse(null);
            assertThat(savedImage).isInstanceOf(ProfileImage.class);

            User reloadedUser = userRepository.findById(professorUser.getUserId()).orElseThrow();
            assertThat(reloadedUser.getAvatar()).isEqualTo(result.url());
        }

        @Test
        void uploadProfilePictureReplacesExistingProfilePictureAndUpdatesAvatar() throws Exception {
            ProfileImage existingImage = imageRepository.save(ImageTestData.newProfilePicture(professorUser));
            professorUser.setAvatar(existingImage.getUrl());
            userRepository.saveAndFlush(professorUser);

            MockMultipartFile replacementImageFile = createValidImageFile("profile-picture-replacement.jpg");

            ImageDTO result = api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .multipartPostAndRead(
                    API_BASE_PATH + "/upload/profile-picture",
                    List.of(replacementImageFile),
                    new TypeReference<ImageDTO>() {},
                    201
                );

            assertThat(imageRepository.findById(existingImage.getImageId())).isEmpty();

            User reloadedUser = userRepository.findById(professorUser.getUserId()).orElseThrow();
            assertThat(reloadedUser.getAvatar()).isEqualTo(result.url());

            List<Image> uploadedImages = imageRepository.findByUploaderId(professorUser.getUserId());
            assertThat(uploadedImages.stream().filter(ProfileImage.class::isInstance)).hasSize(1);
        }
    }

    @Nested
    class UploadDefaultJobBannerTests {

        @Test
        void uploadDefaultJobBannerSuccessfullyUploadsAsAdmin() throws Exception {
            MockMultipartFile validImageFile = createValidImageFile("default-banner.jpg");
            String url = API_BASE_PATH + "/upload/default-job-banner?departmentId=" + department.getDepartmentId();

            ImageDTO result = api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .multipartPostAndRead(url, List.of(validImageFile), new TypeReference<ImageDTO>() {}, 201);

            assertThat(result).isNotNull();
            assertThat(result.imageId()).isNotNull();
            assertThat(result.imageType()).isEqualTo(ImageType.DEFAULT_JOB_BANNER);
            assertThat(result.uploadedById()).isEqualTo(adminUser.getUserId());
            assertThat(result.departmentId()).isEqualTo(department.getDepartmentId());

            Image savedImage = imageRepository.findById(result.imageId()).orElse(null);
            assertThat(savedImage).isNotNull();
            assertThat(savedImage).isInstanceOf(DepartmentImage.class);
        }

        @Test
        void uploadDefaultJobBannerRequiresAdminRole() throws Exception {
            MockMultipartFile validImageFile = createValidImageFile("default-banner.jpg");
            String url = API_BASE_PATH + "/upload/default-job-banner?departmentId=" + department.getDepartmentId();

            api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .multipartPostAndRead(url, List.of(validImageFile), new TypeReference<ImageDTO>() {}, 403);
        }
    }

    @Nested
    class DeleteImageTests {

        @Test
        void deleteImageAllowsProfessorToDeleteJobBannerFromTheirResearchGroup() {
            User anotherProfessor = UserTestData.newUserAll(UUID.randomUUID(), "another@tum.de", "Another", "Professor");
            anotherProfessor = userRepository.save(anotherProfessor);

            Image jobBannerFromOther = imageRepository.save(ImageTestData.newJobBanner(anotherProfessor, researchGroup));

            api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .deleteAndRead(API_BASE_PATH + "/" + jobBannerFromOther.getImageId(), null, Void.class, 204);

            assertThat(imageRepository.findById(jobBannerFromOther.getImageId())).isEmpty();
        }

        @Test
        void shouldKeepJobBannerWhenProfessorIsOnlyEmployeeOfItsGroup() {
            UserResearchGroupRole membership = new UserResearchGroupRole();
            membership.setUser(professorUser);
            membership.setResearchGroup(secondResearchGroup);
            membership.setRole(UserRole.EMPLOYEE);
            userResearchGroupRoleRepository.save(membership);

            api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .deleteAndRead(API_BASE_PATH + "/" + secondTestImage.getImageId(), null, Void.class, 403);

            assertThat(imageRepository.findById(secondTestImage.getImageId())).isPresent();
        }

        @Test
        void shouldClearAvatarWhenProfilePictureIsDeleted() {
            Image profilePicture = imageRepository.save(ImageTestData.newProfilePicture(professorUser));
            professorUser.setAvatar(profilePicture.getUrl());
            userRepository.save(professorUser);

            api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .deleteAndRead(API_BASE_PATH + "/" + profilePicture.getImageId(), null, Void.class, 204);

            assertThat(userRepository.findById(professorUser.getUserId()).orElseThrow().getAvatar()).isNull();
        }

        @Test
        void deleteImagePreventsNonAdminFromDeletingDefaultImage() {
            Image defaultImage = imageRepository.save(ImageTestData.newDefaultJobBanner(adminUser, department));

            api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .deleteAndRead(API_BASE_PATH + "/" + defaultImage.getImageId(), null, Void.class, 403);

            assertThat(imageRepository.findById(defaultImage.getImageId())).isPresent();
        }

        @Test
        void deleteImageAllowsAdminToDeleteAnyImage() {
            Image defaultImage = imageRepository.save(ImageTestData.newDefaultJobBanner(adminUser, department));

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .deleteAndRead(API_BASE_PATH + "/" + defaultImage.getImageId(), null, Void.class, 204);

            assertThat(imageRepository.findById(defaultImage.getImageId())).isEmpty();
        }

        @Test
        void deleteImagePreventsUserFromDeletingOthersProfilePicture() {
            Image otherUserImage = imageRepository.save(ImageTestData.newProfilePicture(secondProfessorUser));

            api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .deleteAndRead(API_BASE_PATH + "/" + otherUserImage.getImageId(), null, Void.class, 403);

            assertThat(imageRepository.findById(otherUserImage.getImageId())).isPresent();
        }

        @Test
        void deleteImagePreventsUserFromDeletingJobBannerFromDifferentResearchGroup() {
            api
                .with(JwtPostProcessors.jwtUser(professorUser.getUserId(), "ROLE_PROFESSOR"))
                .deleteAndRead(API_BASE_PATH + "/" + secondTestImage.getImageId(), null, Void.class, 403);

            assertThat(imageRepository.findById(secondTestImage.getImageId())).isPresent();
        }
    }

    /**
     * Creates a valid test image file as a MockMultipartFile
     */
    private MockMultipartFile createValidImageFile(String filename) throws Exception {
        BufferedImage image = new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", baos);
        byte[] imageBytes = baos.toByteArray();

        return new MockMultipartFile("file", filename, "image/jpeg", imageBytes);
    }

    private ResearchGroup createTestResearchGroup(String abbreviation, String departmentName) {
        School testSchool = SchoolTestData.saved(schoolRepository, "School for " + abbreviation, abbreviation);
        Department testDepartment = DepartmentTestData.saved(departmentRepository, departmentName, testSchool);

        return ResearchGroupTestData.savedAll(
            researchGroupRepository,
            testDepartment,
            "Prof. " + abbreviation,
            abbreviation + " Research Group",
            abbreviation,
            "Munich",
            abbreviation + " research",
            abbreviation.toLowerCase() + "@tum.de",
            "80333",
            abbreviation + " Street 1",
            "https://" + abbreviation.toLowerCase() + ".tum.de",
            "ACTIVE"
        );
    }

    private Image createDefaultJobBanner(Department department) {
        return imageRepository.save(ImageTestData.newDefaultJobBanner(adminUser, department));
    }
}
