/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  License, v. 2.0. If a copy of the MPL was not distributed with this
 *  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package com.farao_community.farao.gridcapa_core_cc.app.configuration;

import com.farao_community.farao.gridcapa_core_cc.common.configuration.PisaHvdcConfiguration;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * @author Vincent Bochet {@literal <vincent.bochet at rte-france.com>}
 */
@SpringBootTest
class PisaHvdcConfigurationTest {
    @Autowired
    PisaHvdcConfiguration pisaHvdcConfiguration;

    @Test
    void autowiredConfiguration() {
        Assertions.assertThat(pisaHvdcConfiguration).isNotNull();
        Assertions.assertThat(pisaHvdcConfiguration.getVirtualHubCodes())
            .containsExactlyInAnyOrder("IT_PISA1", "FR_PISA1", "IT_PISA2", "FR_PISA2");
    }
}
