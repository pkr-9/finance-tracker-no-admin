import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, it, vi } from 'vitest';
import { TextField } from './TextField';
import { Button } from './Button';
it('connects labels, hints and validation errors for keyboard and screen readers', async () => {
  render(<TextField label="Amount" hint="Enter rupees" error="Review the amount" />);
  const input = screen.getByRole('textbox', { name: 'Amount' });
  expect(input).toHaveAccessibleDescription('Enter rupees Review the amount');
  expect(input).toHaveAttribute('aria-invalid', 'true');
  await userEvent.click(screen.getByText('Amount')); expect(input).toHaveFocus();
});
it('prevents duplicate submission while a command is pending', async () => {
  const click = vi.fn(); render(<Button pending onClick={click}>Save</Button>);
  const button = screen.getByRole('button', { name: 'Please wait…' });
  await userEvent.click(button); expect(click).not.toHaveBeenCalled(); expect(button).toHaveAttribute('aria-busy', 'true');
});
