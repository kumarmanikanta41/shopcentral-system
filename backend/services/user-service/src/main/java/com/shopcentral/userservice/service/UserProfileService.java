package com.shopcentral.userservice.service;

import com.shopcentral.userservice.api.dto.AddressRequest;
import com.shopcentral.userservice.api.dto.AddressResponse;
import com.shopcentral.userservice.api.dto.ProfileResponse;
import com.shopcentral.userservice.api.dto.ProfileUpdateRequest;
import com.shopcentral.userservice.domain.AddressType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
public class UserProfileService {
    private static final String ADDRESS_COLUMNS = """
            id, address_type, recipient_name, phone_e164, address_line_1, address_line_2,
            locality, administrative_area, postal_code, country_code, is_default, created_at, updated_at
            """;

    private final JdbcTemplate jdbc;

    public UserProfileService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public ProfileResponse getProfile(long userId) {
        ensureProfile(userId);
        return jdbc.queryForObject("""
                SELECT user_id, first_name, last_name, phone_e164, date_of_birth, created_at, updated_at
                FROM user_profiles WHERE user_id = ?
                """, this::mapProfile, userId);
    }

    @Transactional
    public ProfileResponse updateProfile(long userId, ProfileUpdateRequest request) {
        ensureProfile(userId);
        jdbc.update("""
                UPDATE user_profiles
                SET first_name = ?, last_name = ?, phone_e164 = ?, date_of_birth = ?
                WHERE user_id = ?
                """, request.firstName(), request.lastName(), request.phoneE164(),
                request.dateOfBirth(), userId);
        return getProfile(userId);
    }

    @Transactional(readOnly = true)
    public List<AddressResponse> listAddresses(long userId) {
        return jdbc.query("""
                SELECT %s FROM user_addresses WHERE user_id = ? ORDER BY id
                """.formatted(ADDRESS_COLUMNS), this::mapAddress, userId);
    }

    @Transactional(readOnly = true)
    public AddressResponse getAddress(long userId, long addressId) {
        return findAddress(userId, addressId);
    }

    @Transactional
    public AddressResponse createAddress(long userId, AddressRequest request) {
        if (request.defaultAddress()) {
            clearDefault(userId, request.addressType());
        }
        jdbc.update("""
                INSERT INTO user_addresses
                    (user_id, address_type, recipient_name, phone_e164, address_line_1, address_line_2,
                     locality, administrative_area, postal_code, country_code, is_default)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, userId, request.addressType().name(), request.recipientName(), request.phoneE164(),
                request.addressLine1(), request.addressLine2(), request.locality(),
                request.administrativeArea(), request.postalCode(), request.countryCode(),
                request.defaultAddress());
        long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return findAddress(userId, id);
    }

    @Transactional
    public AddressResponse updateAddress(long userId, long addressId, AddressRequest request) {
        findAddress(userId, addressId);
        if (request.defaultAddress()) {
            clearDefault(userId, request.addressType());
        }
        jdbc.update("""
                UPDATE user_addresses
                SET address_type = ?, recipient_name = ?, phone_e164 = ?, address_line_1 = ?,
                    address_line_2 = ?, locality = ?, administrative_area = ?, postal_code = ?,
                    country_code = ?, is_default = ?
                WHERE user_id = ? AND id = ?
                """, request.addressType().name(), request.recipientName(), request.phoneE164(),
                request.addressLine1(), request.addressLine2(), request.locality(),
                request.administrativeArea(), request.postalCode(), request.countryCode(),
                request.defaultAddress(), userId, addressId);
        return findAddress(userId, addressId);
    }

    @Transactional
    public void deleteAddress(long userId, long addressId) {
        int deleted = jdbc.update("DELETE FROM user_addresses WHERE user_id = ? AND id = ?", userId, addressId);
        if (deleted == 0) {
            throw new ResponseStatusException(NOT_FOUND, "Address not found");
        }
    }

    private void ensureProfile(long userId) {
        jdbc.update("INSERT IGNORE INTO user_profiles (user_id) VALUES (?)", userId);
    }

    private void clearDefault(long userId, AddressType type) {
        jdbc.update("""
                UPDATE user_addresses SET is_default = FALSE
                WHERE user_id = ? AND address_type = ? AND is_default = TRUE
                """, userId, type.name());
    }

    private AddressResponse findAddress(long userId, long addressId) {
        List<AddressResponse> addresses = jdbc.query("""
                SELECT %s FROM user_addresses WHERE user_id = ? AND id = ?
                """.formatted(ADDRESS_COLUMNS), this::mapAddress, userId, addressId);
        if (addresses.isEmpty()) {
            throw new ResponseStatusException(NOT_FOUND, "Address not found");
        }
        return addresses.getFirst();
    }

    private ProfileResponse mapProfile(ResultSet rs, int rowNumber) throws SQLException {
        return new ProfileResponse(
                rs.getLong("user_id"),
                rs.getString("first_name"),
                rs.getString("last_name"),
                rs.getString("phone_e164"),
                rs.getObject("date_of_birth", LocalDate.class),
                localDateTime(rs, "created_at"),
                localDateTime(rs, "updated_at"));
    }

    private AddressResponse mapAddress(ResultSet rs, int rowNumber) throws SQLException {
        return new AddressResponse(
                rs.getLong("id"),
                AddressType.valueOf(rs.getString("address_type")),
                rs.getString("recipient_name"),
                rs.getString("phone_e164"),
                rs.getString("address_line_1"),
                rs.getString("address_line_2"),
                rs.getString("locality"),
                rs.getString("administrative_area"),
                rs.getString("postal_code"),
                rs.getString("country_code"),
                rs.getBoolean("is_default"),
                localDateTime(rs, "created_at"),
                localDateTime(rs, "updated_at"));
    }

    private static LocalDateTime localDateTime(ResultSet rs, String column) throws SQLException {
        return rs.getTimestamp(column).toLocalDateTime();
    }
}
