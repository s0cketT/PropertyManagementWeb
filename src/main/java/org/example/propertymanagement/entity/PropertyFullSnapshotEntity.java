package org.example.propertymanagement.entity;

import java.math.BigDecimal;

/**
 * Снимок объекта из RPC {@code get_properties_with_favorite}.
 */
public record PropertyFullSnapshotEntity(
        int propertyId,
        String title,
        BigDecimal price,
        BigDecimal area,
        String description,
        String currencyCode,
        String propertyTypeName,
        String dealTypeName,
        String moderationStatus,
        String country,
        String region,
        String city,
        String street,
        String addressHouse,
        BigDecimal latitude,
        BigDecimal longitude,
        String[] imageUrls,
        ApartmentDetails apartment,
        RoomDetails room,
        HouseDetails houseDetails,
        CommercialDetails commercial,
        GarageDetails garage,
        String[] buildingAmenities,
        String[] houseAmenities,
        String[] commercialAmenities
) {
    public record ApartmentDetails(
            Integer rooms,
            Boolean walkthrough,
            BigDecimal livingArea,
            BigDecimal kitchenArea,
            Integer floor,
            Integer totalFloors,
            BigDecimal ceilingHeight,
            Integer yearBuilt,
            String bathroomType,
            String balconyType,
            String repairType,
            String wallMaterial
    ) {
    }

    public record RoomDetails(
            Integer roomsTotal,
            Integer roomsForSale,
            BigDecimal saleArea,
            BigDecimal kitchenArea,
            Integer floor,
            Integer totalFloors,
            BigDecimal ceilingHeight,
            String bathroomType,
            String repairType,
            String wallMaterial
    ) {
    }

    public record HouseDetails(
            Integer rooms,
            String houseType,
            BigDecimal landArea,
            BigDecimal livingArea,
            BigDecimal kitchenArea,
            Integer floors,
            BigDecimal ceilingHeight,
            Integer yearBuilt,
            String wallMaterial,
            String roofType,
            String heatingType,
            String waterType,
            String gasType
    ) {
    }

    public record CommercialDetails(
            Integer rooms,
            String commercialType,
            Integer floor,
            Integer totalFloors,
            String repairType
    ) {
    }

    public record GarageDetails(
            String heatingType,
            String parkingType
    ) {
    }
}
