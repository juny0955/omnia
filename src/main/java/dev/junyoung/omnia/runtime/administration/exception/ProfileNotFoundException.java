package dev.junyoung.omnia.runtime.administration.exception;

import java.util.UUID;

public class ProfileNotFoundException extends RuntimeException {

	public ProfileNotFoundException(UUID profileId) {
		super("프로필을 찾을 수 없습니다: " + profileId);
	}
}
