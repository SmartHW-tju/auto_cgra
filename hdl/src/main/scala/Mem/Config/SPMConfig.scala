/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package rsat.mem.config

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.util.genericbundle.GenericParameterizedBundle

/** Scratchpad parameters.
 *
 * These parameters are used on Scratchpad modules.
 */
case class SPMParams() {
    val ndim: Int = 6
    val mem_depth: Int = 128
    val mem_latency: Int = 2
    val mem_unit_bits: Int = 64
    val mask_bits: Int = 4
    val config_type: Int = 2

  require(config_type == 2,
  s"\n\n[RSAT] [SPMParams] config_type must equal than 2\n\n")
}
/** VCRBase. Parametrize base class. */
abstract class SPMBase(implicit p: Parameters) extends GenericParameterizedBundle(p)
