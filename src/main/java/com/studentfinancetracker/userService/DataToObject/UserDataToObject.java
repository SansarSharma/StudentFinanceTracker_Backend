package com.studentfinancetracker.userService.DataToObject;

import com.studentfinancetracker.userService.DataToObject.Request.Private.InternalUserStateRequest;
import com.studentfinancetracker.userService.DataToObject.Request.Private.PasswordCheckRequest;
import com.studentfinancetracker.userService.DataToObject.Request.UserRequest;
import com.studentfinancetracker.userService.DataToObject.Respond.Private.InternalUserResponse;
import com.studentfinancetracker.userService.DataToObject.Respond.Public.UserResponse;
import com.studentfinancetracker.userService.Service.UserService;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Sits between the user controllers and UserService: unpacks request records, calls the service and
 * converts the resulting entity into the public or the internal response record.
 *
 * Used by: UserController, InternalUserController.
 * Uses: UserService, UserResponse, InternalUserResponse.
 */
@Component
public class UserDataToObject {

   private final UserService userService;

   public UserDataToObject(UserService userService) {
       this.userService = userService;
   }

   public UserResponse get(Long id) {
       return UserResponse.from(userService.getById(id));
   }

   public InternalUserResponse registerInternal(UserRequest request) {
       return InternalUserResponse.from(userService.register(request.username(), request.password()));
   }

   public InternalUserResponse verifyInternal(UserRequest request) {
       return InternalUserResponse.from(userService.verifyCredentials(request.username(), request.password()));
   }

   public InternalUserResponse setState(Long id, InternalUserStateRequest request) {
       return InternalUserResponse.from(userService.setAccountState(id, request.state()));
   }

   public List<InternalUserResponse> listInternal() {
       return userService.listAll().stream().map(InternalUserResponse::from).toList();
   }

   public InternalUserResponse getInternal(Long id) {
       return InternalUserResponse.from(userService.getById(id));
   }

   public InternalUserResponse checkPasswordInternal(Long id, PasswordCheckRequest request) {
       return InternalUserResponse.from(userService.checkPassword(id, request.password()));
   }

   public InternalUserResponse markDeletedInternal(Long id) {
       return InternalUserResponse.from(userService.markDeleted(id));
   }

}
