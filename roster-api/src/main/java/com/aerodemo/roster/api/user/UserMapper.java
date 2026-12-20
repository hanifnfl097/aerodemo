package com.aerodemo.roster.api.user;

import com.aerodemo.roster.api.user.UserDtos.UserResponse;
import com.aerodemo.roster.persistence.user.UserAccount;
import org.mapstruct.Mapper;

@Mapper
interface UserMapper {

  UserResponse toResponse(UserAccount user);
}
