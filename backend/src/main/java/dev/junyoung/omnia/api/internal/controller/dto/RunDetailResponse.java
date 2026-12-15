package dev.junyoung.omnia.api.internal.controller.dto;

import java.util.List;

import dev.junyoung.omnia.runtime.history.RunDetail;

public record RunDetailResponse(RunResponse run, List<RunItemResponse> items) {

	public static RunDetailResponse from(RunDetail d) {
		return new RunDetailResponse(RunResponse.from(d.run()), d.items().stream().map(RunItemResponse::from).toList());
	}
}
