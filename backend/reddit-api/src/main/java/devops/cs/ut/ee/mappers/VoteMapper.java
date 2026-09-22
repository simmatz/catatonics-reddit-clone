package devops.cs.ut.ee.mappers;

import devops.cs.ut.ee.dto.response.VoteCountResponse;
import org.springframework.stereotype.Component;

@Component
public class VoteMapper {

    public VoteCountResponse toCountResponse(long count) {
        return VoteCountResponse.builder()
            .count(count)
            .build();
    }
}
