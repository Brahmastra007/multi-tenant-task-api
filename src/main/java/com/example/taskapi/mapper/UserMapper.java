package com.example.taskapi.mapper;

import com.example.taskapi.domain.User;
import com.example.taskapi.dto.UserResponse;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/**
 * Implemented at compile time by MapStruct. unmappedTargetPolicy only checks the response's fields, so
 * entity fields with no counterpart in UserResponse (passwordHash, organizationId) are simply left out.
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface UserMapper {

	UserResponse toResponse(User user);

}
