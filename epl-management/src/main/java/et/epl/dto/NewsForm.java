package et.epl.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.web.multipart.MultipartFile;

/** Create / edit a news item on /admin/news. The body is plain text with line breaks. */
@Getter
@Setter
@NoArgsConstructor
public class NewsForm {

    @NotBlank(message = "{validation.newsForm.enterATitle}")
    @Size(max = 150, message = "{validation.newsForm.theTitleCanHaveAt}")
    private String title;

    @NotBlank(message = "{validation.newsForm.enterAShortSummary}")
    @Size(max = 300, message = "{validation.newsForm.theSummaryCanHaveAt}")
    private String summary;

    @Size(max = 20000, message = "{validation.newsForm.theTextCanHaveAt}")
    private String body;

    /** Optional: news about one club. */
    private Integer clubId;

    /** Optional photo: JPG, PNG or WEBP, max 2 MB. */
    private MultipartFile image;

    /** Edit form: tick to remove the current photo. */
    private boolean removeImage;
}
