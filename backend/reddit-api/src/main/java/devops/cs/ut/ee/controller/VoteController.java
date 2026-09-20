package devops.cs.ut.ee.controller;

import devops.cs.ut.ee.dto.response.VoteCountResponse;
import devops.cs.ut.ee.service.VoteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/posts/{postId}")
public class VoteController {

    private final VoteService voteService;

    @PostMapping("/vote/up")
    @Operation(
        summary = "Upvote a post",
        security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Post upvoted successfully"),
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "404", description = "Post not found")
    })
    public VoteCountResponse upvote(@PathVariable Long postId, @AuthenticationPrincipal Jwt jwt) {
        var userId = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
        return voteService.upvote(postId, userId);
    }

    @PostMapping("/vote/down")
    @Operation(
        summary = "Downvote a post",
        security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Post downvoted successfully"),
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "404", description = "Post not found")
    })
    public VoteCountResponse downvote(@PathVariable Long postId, @AuthenticationPrincipal Jwt jwt) {
        var userId = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
        return voteService.downvote(postId, userId);
    }

    @GetMapping("/votes/count")
    @Operation(
        summary = "Get the net vote count for a post",
        description = "Returns upvotes minus downvotes. Authentication is not required.",
        security = {})
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Vote count retrieved successfully")
    })
    public VoteCountResponse getVoteCount(@PathVariable Long postId) {
        return voteService.getVoteCount(postId);
    }
}
