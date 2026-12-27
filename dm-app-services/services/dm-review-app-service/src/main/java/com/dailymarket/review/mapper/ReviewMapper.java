package com.dailymarket.review.mapper;

import com.dailymarket.review.domain.ReviewComment;
import com.dailymarket.review.dto.ReviewDtos.CommentView;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface ReviewMapper {

    @Mapping(target = "id", expression = "java(comment.getPublicId().toString())")
    @Mapping(target = "author", source = "authorName")
    @Mapping(target = "text", source = "body")
    @Mapping(target = "at", source = "createdAt")
    @Mapping(target = "staff", expression = "java(comment.isStaff())")
    CommentView toView(ReviewComment comment);
}