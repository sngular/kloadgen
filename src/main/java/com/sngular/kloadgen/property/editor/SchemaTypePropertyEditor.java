/*
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  * License, v. 2.0. If a copy of the MPL was not distributed with this
 *  * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.sngular.kloadgen.property.editor;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.beans.PropertyDescriptor;
import java.beans.PropertyEditorSupport;
import java.util.Objects;

import javax.swing.JComboBox;
import javax.swing.JPanel;

import com.sngular.kloadgen.common.SchemaTypeEnum;
import lombok.extern.slf4j.Slf4j;
import org.apache.jmeter.gui.ClearGui;
import org.apache.jmeter.testbeans.gui.TestBeanPropertyEditor;

@Slf4j
public class SchemaTypePropertyEditor extends PropertyEditorSupport implements ActionListener, TestBeanPropertyEditor, ClearGui {

  private final JPanel panel = new JPanel();

  private final JComboBox<String> schemaTypeComboBox = new JComboBox<>();

  public SchemaTypePropertyEditor() {
    this.init();
  }

  public SchemaTypePropertyEditor(final Object source) {
    super(source);
    this.init();
    this.setValue(source);
  }

  public SchemaTypePropertyEditor(final PropertyDescriptor propertyDescriptor) {
    super(propertyDescriptor);
    this.init();
  }

  private void init() {
    for (final SchemaTypeEnum schemaType : SchemaTypeEnum.values()) {
      schemaTypeComboBox.addItem(schemaType.name());
    }
    schemaTypeComboBox.setEditable(true);
    panel.setLayout(new BorderLayout());
    panel.add(schemaTypeComboBox, BorderLayout.CENTER);
    schemaTypeComboBox.addActionListener(this);
  }

  @Override
  public final void actionPerformed(final ActionEvent event) {
    super.setValue(schemaTypeComboBox.getSelectedItem());
  }

  @Override
  public final void clearGui() {
    schemaTypeComboBox.setSelectedItem("");
  }

  @Override
  public final void setDescriptor(final PropertyDescriptor descriptor) {
    super.setSource(descriptor);
  }

  @Override
  public final Component getCustomEditor() {
    return this.panel;
  }

  @Override
  public final String getAsText() {
    final Object value = getValue();
    return value == null ? "" : value.toString();
  }

  @Override
  public final void setAsText(final String value) throws IllegalArgumentException {
    super.setValue(value);
    schemaTypeComboBox.setSelectedItem(value);
  }

  @Override
  public final void setValue(final Object value) {
    if (Objects.nonNull(value)) {
      super.setValue(value);
      schemaTypeComboBox.setSelectedItem(value.toString());
    }
  }

  @Override
  public final Object getValue() {
    return schemaTypeComboBox.getSelectedItem();
  }

  @Override
  public final boolean supportsCustomEditor() {
    return true;
  }
}
