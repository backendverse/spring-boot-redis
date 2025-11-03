package com.redis.concept.services;

import com.redis.concept.dao.UserRepository;
import com.redis.concept.models.*;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.BeanUtils;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Service;
import org.springframework.util.ObjectUtils;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import static java.util.Optional.ofNullable;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final RedisService redisService;

    public UserService(final UserRepository userRepository,
                       final RedisService redisService) {
        this.userRepository = userRepository;
        this.redisService = redisService;
        redisService.setExpiryHandler(() -> Pair.of(true, Duration.ofMinutes(10)));
    }

    @PostConstruct
    public void testing() {
        new Thread(() -> {
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
            redisService.expireHash("11", Duration.ofSeconds(30));
            System.out.println("expired");
        }).start();
    }

    //    @CachePut(value = "USERS_DATA", key = "#result.id")
    public User createUser(CreateUserRequest userRequest) {
        User user = new User();
        user.setId(UUID.randomUUID().toString());
        BeanUtils.copyProperties(userRequest, user);
        user = userRepository.save(user);
        redisService.cacheData(user.getCityId(), user.getId(), user, null);
        return user;
    }

    public UserResponse getAllUsers(UserSearchRequest userSearchRequest) {
        Sort sort = Sort.by(userSearchRequest.getSortKey());
        if (userSearchRequest.getSortValue().equalsIgnoreCase("asc")) {
            sort = sort.ascending();
        } else {
            sort = sort.descending();
        }

        Pageable pageable = PageRequest.of(userSearchRequest.getPage(), userSearchRequest.getSize(), sort);
//        Page<User> userData = userRepository.findAll(pageable);
        Page<User> userData = userRepository.searchUsersByNameAndEmail(
                userSearchRequest.getName(),
                userSearchRequest.getEmail(),
                pageable);
        return new UserResponse(userData.toList(), userData.getTotalElements());
    }

    //    @CachePut(value = "USERS_DATA", key = "#id")
    public User updateUser(String id, UpdateUserRequest updateUserRequest) {
        User user = getUserById(id);
        if (!ObjectUtils.isEmpty(updateUserRequest.getName())) {
            user.setName(updateUserRequest.getName());
        }
        if (!ObjectUtils.isEmpty(updateUserRequest.getEmail())) {
            user.setEmail(updateUserRequest.getEmail());
        }
        user = userRepository.save(user);
        redisService.cacheData(user.getCityId(), user.getId(), user, null);
        return user;
    }

    //    @CacheEvict(value = "USERS_DATA", key = "#id")
    public void deleteUser(String id) {
        User user = getUserById(id);
        userRepository.deleteById(id);
        redisService.evictDataFromHash(user.getCityId(), user.getId());
    }

    //    @Cacheable(value = "USERS_DATA", key = "#id")
    public User getUserById(String id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("User Not Found With Given Id : ".concat(id)));
    }

    public User getById(String id, String cityId) {
        return Optional
                .ofNullable(redisService.getCachedData(cityId, id, User.class))
                .orElseGet(() -> userRepository.findByIdAndCityId(id, cityId).map(user -> {
                    redisService.cacheData(user.getCityId(), user.getId(), user, null);
                    return user;
                }).orElseThrow(() -> new RuntimeException("User Not Found With Given Id : ".concat(id))));

    }

}
