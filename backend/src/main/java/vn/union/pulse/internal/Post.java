package vn.union.pulse.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@Entity
@Table(name = "posts")
public class Post {

    @Id
    private UUID id;

    @Column(name = "author_id")
    private UUID authorId;

    @Column(name = "school_id")
    private Short schoolId;

    @Column(name = "campus_id")
    private Short campusId;

    private String type;

    @Column(name = "is_anonymous")
    private boolean anonymous;

    private String content;

    @Column(name = "location_tag")
    private String locationTag;

    @Column(name = "seen_at")
    private Instant seenAt;

    private String status;

    @Column(name = "reaction_count", insertable = false)
    private Integer reactionCount;

    @Column(name = "comment_count", insertable = false)
    private Integer commentCount;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;
}
