package com.boxaro.catalog;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface CatalogMapper {

    @Mapping(target = "parentId", source = "parent.id")
    @Mapping(target = "parentName", source = "parent.name")
    CatalogDtos.CategoryDto toCategoryDto(Category entity);

    @Mapping(target = "isActive", source = "active")
    CatalogDtos.TaxRateDto toTaxRateDto(TaxRate entity);

    @Mapping(target = "categoryId", source = "category.id")
    @Mapping(target = "categoryName", source = "category.name")
    @Mapping(target = "taxRateId", source = "taxRate.id")
    @Mapping(target = "taxRateName", source = "taxRate.name")
    @Mapping(target = "taxRatePercent", source = "taxRate.ratePercent")
    @Mapping(target = "isActive", source = "active")
    CatalogDtos.ProductDto toProductDto(Product entity);

    @Mapping(target = "categoryName", source = "category.name")
    @Mapping(target = "isActive", source = "active")
    CatalogDtos.ProductSummaryDto toProductSummaryDto(Product entity);
}
