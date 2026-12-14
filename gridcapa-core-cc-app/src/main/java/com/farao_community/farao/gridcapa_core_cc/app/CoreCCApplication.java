/*
 * Copyright (c) 2023, RTE (http://www.rte-france.com)
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  License, v. 2.0. If a copy of the MPL was not distributed with this
 *  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package com.farao_community.farao.gridcapa_core_cc.app;

import com.farao_community.farao.gridcapa_core_cc.app.configuration.UrlWhitelistConfiguration;
import com.farao_community.farao.gridcapa_core_cc.common.configuration.PisaHvdcConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * @author Mohamed BenRejeb {@literal <mohamed.ben-rejeb at rte-france.com>}
 */
@SpringBootApplication(scanBasePackages = {
    "com.farao_community.farao.gridcapa_core_cc.app", "com.farao_community.farao.gridcapa_core_cc.common"
})
@EnableConfigurationProperties({UrlWhitelistConfiguration.class, PisaHvdcConfiguration.class})
public class CoreCCApplication {

    public static void main(String[] args) {
        SpringApplication.run(CoreCCApplication.class, args);
    }

}
