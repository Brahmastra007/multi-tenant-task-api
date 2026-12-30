package com.example.taskapi.mapper;

import com.example.taskapi.domain.Project;
import com.example.taskapi.dto.ProjectResponse;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/** Implemented at compile time by MapStruct (see target/generated-sources/annotations). */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ProjectMapper {

	/** Fields with the same name are copied automatically. */
	ProjectResponse toResponse(Project project);

}
