package com.example.taskapi.mapper;

import com.example.taskapi.domain.Task;
import com.example.taskapi.dto.TaskResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/** Implemented at compile time by MapStruct (see target/generated-sources/annotations). */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface TaskMapper {

	/**
	 * Only the ids of project and assignee are read. Called after the transaction has ended, where a
	 * lazy proxy can still return its id but loading any other field would throw LazyInitializationException.
	 * MapStruct adds the null check: an unassigned task gets assigneeId = null.
	 */
	@Mapping(target = "projectId", source = "project.id")
	@Mapping(target = "assigneeId", source = "assignee.id")
	TaskResponse toResponse(Task task);

}
