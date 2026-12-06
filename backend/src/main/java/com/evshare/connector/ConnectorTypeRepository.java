package com.evshare.connector;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface ConnectorTypeRepository extends JpaRepository<ConnectorType, String> {

    List<ConnectorType> findByActiveTrueOrderBySortOrderAscCodeAsc();
}
